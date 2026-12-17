package sn.sentinelle.conservation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.detection.VerrouExecution;
import sn.sentinelle.detection.VerrouExecution.Verrou;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.journal.JournalAuditService;
import sn.sentinelle.journal.ResultatJournal;
import sn.sentinelle.semantique.MagasinFaits;
import sn.sentinelle.web.ConflitException;

/**
 * Purge selon la durée de conservation (EF-ADM-04, L7.4). Pour un établissement, la limite est
 * {@code maintenant − conservation_mois} (calendrier UTC). Sont supprimés :
 *
 * <ul>
 *   <li>les faits d'événements antérieurs à la limite ({@link MagasinFaits#purgerAvant}) ;
 *   <li>les alertes <em>clôturées</em> dont l'événement, la dernière détection et le dernier
 *       événement de revue sont antérieurs à la limite, avec leur historique ; une alerte encore en
 *       revue est toujours conservée ;
 *   <li>les lots d'ingestion terminés reçus avant la limite : ligne, rejets, rapport et fichier
 *       déposé.
 * </ul>
 *
 * Le journal d'audit de l'outil n'est jamais purgé (ajout seul, docs/07 §4) ; chaque purge y est
 * inscrite avec son bilan (action {@code PURGE}). La purge prend le verrou d'exécution de
 * l'établissement : elle ne tourne pas pendant une détection.
 */
@Service
public class PurgeService {

  public static final String ACTION = "PURGE";

  private static final Logger LOG = LoggerFactory.getLogger(PurgeService.class);

  /** Ce qu'une purge a supprimé. */
  public record Bilan(
      String etablissement,
      Instant limite,
      int conservationMois,
      long acces,
      long sessions,
      long relationsDeSoin,
      long triplets,
      long alertes,
      long lots) {

    String resume() {
      return "conservation "
          + conservationMois
          + " mois, limite "
          + limite
          + " : "
          + acces
          + " accès, "
          + sessions
          + " session(s), "
          + relationsDeSoin
          + " relation(s) de soin ("
          + triplets
          + " triplets), "
          + alertes
          + " alerte(s), "
          + lots
          + " lot(s)";
    }
  }

  private final EtablissementService etablissements;
  private final MagasinFaits magasin;
  private final VerrouExecution verrou;
  private final JdbcTemplate jdbc;
  private final TransactionTemplate transaction;
  private final JournalAuditService journal;
  private final Path repertoireLots;
  private final Clock horloge;

  public PurgeService(
      EtablissementService etablissements,
      MagasinFaits magasin,
      VerrouExecution verrou,
      JdbcTemplate jdbc,
      PlatformTransactionManager transactions,
      JournalAuditService journal,
      SentinelleProperties proprietes,
      Clock horloge) {
    this.etablissements = etablissements;
    this.magasin = magasin;
    this.verrou = verrou;
    this.jdbc = jdbc;
    this.transaction = new TransactionTemplate(transactions);
    this.journal = journal;
    this.repertoireLots = proprietes.lots();
    this.horloge = horloge;
  }

  /** Limite de conservation d'un établissement : maintenant moins sa durée de conservation. */
  public Instant limite(Etablissement etab) {
    return horloge
        .instant()
        .atZone(ZoneOffset.UTC)
        .minusMonths(etab.getConservationMois())
        .toInstant();
  }

  /**
   * Purge un établissement.
   *
   * @param demandeur utilisateur à l'origine de la purge, ou {@code planificateur}
   * @throws ConflitException si une exécution de détection ou une autre purge est en cours
   */
  public Bilan purger(String codeEtablissement, String demandeur) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    String code = etab.getCode();
    try (Verrou pris =
        verrou
            .tenter(code)
            .orElseThrow(
                () ->
                    new ConflitException(
                        "Une exécution ou une purge est en cours pour l'établissement « "
                            + code
                            + " » ; réessayer plus tard."))) {
      Instant limite = limite(etab);
      try {
        Bilan bilan = executer(etab, limite);
        journal.ecrire(demandeur, code, ACTION, bilan.resume(), null, ResultatJournal.SUCCES);
        LOG.info("Retention purge for {}: {}", code, bilan.resume());
        return bilan;
      } catch (RuntimeException e) {
        journal.ecrire(
            demandeur,
            code,
            ACTION,
            "conservation " + etab.getConservationMois() + " mois, limite " + limite + " : échec",
            null,
            ResultatJournal.ERREUR);
        throw e;
      }
    }
  }

  private Bilan executer(Etablissement etab, Instant limite) {
    MagasinFaits.BilanPurge faits = magasin.purgerAvant(etab.getCode(), limite);
    Timestamp t = Timestamp.from(limite);
    long[] compteurs = new long[2];
    List<UUID> lotsSupprimes =
        transaction.execute(
            statut -> {
              List<UUID> alertes =
                  jdbc.queryForList(
                      "SELECT a.id FROM alerte a WHERE a.etablissement_id = ?"
                          + " AND a.statut = 'CLOTUREE' AND a.derniere_detection_le < ?"
                          + " AND COALESCE(a.horodatage_evenement, a.derniere_detection_le) < ?"
                          + " AND NOT EXISTS (SELECT 1 FROM evenement_alerte e"
                          + " WHERE e.alerte_id = a.id AND e.horodatage >= ?)",
                      UUID.class,
                      etab.getId(),
                      t,
                      t,
                      t);
              for (List<UUID> paquet : paquets(alertes)) {
                Object[] ids = paquet.toArray();
                jdbc.update(
                    "DELETE FROM evenement_alerte WHERE alerte_id = ANY (?)",
                    ps -> ps.setArray(1, ps.getConnection().createArrayOf("uuid", ids)));
                jdbc.update(
                    "DELETE FROM alerte WHERE id = ANY (?)",
                    ps -> ps.setArray(1, ps.getConnection().createArrayOf("uuid", ids)));
              }
              compteurs[0] = alertes.size();
              List<UUID> lots =
                  jdbc.queryForList(
                      "DELETE FROM lot_ingestion WHERE etablissement_id = ? AND recu_le < ?"
                          + " AND statut NOT IN ('RECU', 'EN_COURS') RETURNING id",
                      UUID.class,
                      etab.getId(),
                      t);
              compteurs[1] = lots.size();
              return lots;
            });
    for (UUID lot : lotsSupprimes) {
      supprimerFichier(repertoireLots.resolve(etab.getCode()).resolve(lot.toString()));
    }
    return new Bilan(
        etab.getCode(),
        limite,
        etab.getConservationMois(),
        faits.acces(),
        faits.sessions(),
        faits.relationsDeSoin(),
        faits.triplets(),
        compteurs[0],
        compteurs[1]);
  }

  private static List<List<UUID>> paquets(List<UUID> ids) {
    int taille = 1000;
    return java.util.stream.IntStream.range(0, (ids.size() + taille - 1) / taille)
        .mapToObj(i -> ids.subList(i * taille, Math.min(ids.size(), (i + 1) * taille)))
        .toList();
  }

  private static void supprimerFichier(Path fichier) {
    try {
      Files.deleteIfExists(fichier);
    } catch (IOException e) {
      LOG.warn("Purge: could not delete stored lot file {}", fichier.getFileName(), e);
    }
  }
}
