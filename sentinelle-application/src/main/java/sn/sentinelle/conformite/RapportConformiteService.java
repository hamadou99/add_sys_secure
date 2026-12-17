package sn.sentinelle.conformite;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.sentinelle.alerte.Qualification;
import sn.sentinelle.alerte.TypeEvenement;
import sn.sentinelle.detection.RegleDetection;
import sn.sentinelle.detection.RegleDetectionRepository;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.journal.JournalAuditService;
import sn.sentinelle.securite.PerimetreAlertes;
import sn.sentinelle.securite.Utilisateur;
import sn.sentinelle.semantique.Gravite;
import sn.sentinelle.web.InvalideException;

/**
 * Calcul du rapport de conformité (EF-CON-06, L7.2) à partir de PostgreSQL : lots, exécutions,
 * alertes et leur historique, journal d'audit de l'outil. L'état d'une alerte à une date est
 * reconstitué depuis son historique (création, clôtures, réouvertures), pas depuis son état actuel
 * : un rapport sur une période passée reste juste.
 */
@Service
public class RapportConformiteService {

  /** Période la plus longue acceptée. */
  static final int JOURS_MAX = 366;

  private final EtablissementService etablissements;
  private final RegleDetectionRepository regles;
  private final JournalAuditService journal;
  private final JdbcTemplate jdbc;
  private final Clock horloge;

  public RapportConformiteService(
      EtablissementService etablissements,
      RegleDetectionRepository regles,
      JournalAuditService journal,
      JdbcTemplate jdbc,
      Clock horloge) {
    this.etablissements = etablissements;
    this.regles = regles;
    this.journal = journal;
    this.jdbc = jdbc;
    this.horloge = horloge;
  }

  private record AlerteLue(
      UUID id,
      String code,
      Gravite gravite,
      String sujet,
      String service,
      Instant evenement,
      Instant creee) {}

  private record Evt(
      UUID alerte, TypeEvenement type, Instant quand, String acteur, String contenu) {}

  /**
   * @param debut premier jour inclus ; par défaut le premier jour du mois précédent
   * @param fin dernier jour inclus ; par défaut le dernier jour du mois précédent
   * @throws InvalideException période inversée, future ou de plus de 366 jours
   */
  @Transactional(readOnly = true)
  public RapportConformite calculer(
      String codeEtablissement, LocalDate debut, LocalDate fin, Utilisateur u) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    ZoneId fuseau = fuseau(etab);
    Instant maintenant = horloge.instant();
    LocalDate aujourdhui = LocalDate.ofInstant(maintenant, fuseau);
    if (debut == null && fin == null) {
      debut = aujourdhui.withDayOfMonth(1).minusMonths(1);
      fin = aujourdhui.withDayOfMonth(1).minusDays(1);
    } else if (debut == null) {
      debut = fin.withDayOfMonth(1);
    } else if (fin == null) {
      fin =
          debut.plusMonths(1).minusDays(1).isAfter(aujourdhui)
              ? aujourdhui
              : debut.plusMonths(1).minusDays(1);
    }
    if (fin.isBefore(debut)) {
      throw new InvalideException("La fin de la période précède son début.");
    }
    if (ChronoUnit.DAYS.between(debut, fin) + 1 > JOURS_MAX) {
      throw new InvalideException("La période ne peut dépasser " + JOURS_MAX + " jours.");
    }
    if (debut.isAfter(aujourdhui)) {
      throw new InvalideException("La période commence dans le futur.");
    }
    Instant de = debut.atStartOfDay(fuseau).toInstant();
    Instant a = fin.plusDays(1).atStartOfDay(fuseau).toInstant();
    PerimetreAlertes perimetre = PerimetreAlertes.lecture(u);

    Map<String, RegleDetection> catalogue = new TreeMap<>();
    regles.findAll().forEach(r -> catalogue.put(r.getCode(), r));

    List<AlerteLue> alertes =
        jdbc
            .query(
                "SELECT id, code, gravite, sujet_id_source, personne_service, horodatage_evenement,"
                    + " premiere_detection_le FROM alerte WHERE etablissement_id = ?"
                    + " AND premiere_detection_le < ?",
                (rs, i) ->
                    new AlerteLue(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        Gravite.valueOf(rs.getString(3)),
                        rs.getString(4),
                        rs.getString(5),
                        instant(rs.getTimestamp(6)),
                        instant(rs.getTimestamp(7))),
                etab.getId(),
                Timestamp.from(a))
            .stream()
            .filter(x -> perimetre.admet(x.code()))
            .toList();
    Map<UUID, AlerteLue> parId = new HashMap<>();
    alertes.forEach(x -> parId.put(x.id(), x));
    Map<UUID, List<Evt>> historiques = new HashMap<>();
    jdbc.query(
        "SELECT e.alerte_id, e.type, e.horodatage, e.acteur, e.contenu FROM evenement_alerte e"
            + " JOIN alerte a ON a.id = e.alerte_id WHERE a.etablissement_id = ?"
            + " AND e.horodatage < ? ORDER BY e.horodatage, e.id",
        rs -> {
          UUID id = rs.getObject(1, UUID.class);
          if (parId.containsKey(id)) {
            historiques
                .computeIfAbsent(id, k -> new ArrayList<>())
                .add(
                    new Evt(
                        id,
                        TypeEvenement.valueOf(rs.getString(2)),
                        instant(rs.getTimestamp(3)),
                        rs.getString(4),
                        rs.getString(5)));
          }
        },
        etab.getId(),
        Timestamp.from(a));

    Map<Gravite, Integer> nouvellesParGravite = new EnumMap<>(Gravite.class);
    for (Gravite g : Gravite.values()) {
      nouvellesParGravite.put(g, 0);
    }
    Map<Qualification, Integer> parQualification = new EnumMap<>(Qualification.class);
    for (Qualification q : Qualification.values()) {
      parQualification.put(q, 0);
    }
    Map<String, int[]> parCode = new TreeMap<>();
    List<Double> traitement = new ArrayList<>();
    List<Double> reponse = new ArrayList<>();
    List<RapportConformite.Incident> incidents = new ArrayList<>();
    int ouvertesDebut = 0;
    int ouvertesFin = 0;
    int demandees = 0;
    int recues = 0;
    int relances = 0;
    for (AlerteLue al : alertes) {
      List<Evt> h = historiques.getOrDefault(al.id(), List.of());
      int[] c = parCode.computeIfAbsent(al.code(), k -> new int[7]);
      if (ouverteA(al, h, de)) {
        ouvertesDebut++;
      }
      if (ouverteA(al, h, a)) {
        ouvertesFin++;
        c[6]++;
      }
      Instant ouverture = al.creee();
      Instant derniereDemande = null;
      boolean comptee = false;
      if (dans(al.creee(), de, a)) {
        nouvellesParGravite.merge(al.gravite(), 1, Integer::sum);
        c[0]++;
        comptee = true;
      }
      for (Evt e : h) {
        switch (e.type()) {
          case REDETECTION, REOUVERTURE -> {
            ouverture = e.quand();
            if (e.type() == TypeEvenement.REDETECTION && dans(e.quand(), de, a) && !comptee) {
              nouvellesParGravite.merge(al.gravite(), 1, Integer::sum);
              c[0]++;
              comptee = true;
            }
          }
          case DEMANDE_JUSTIFICATION -> {
            derniereDemande = e.quand();
            if (dans(e.quand(), de, a)) {
              demandees++;
            }
          }
          case RELANCE -> {
            if (dans(e.quand(), de, a)) {
              relances++;
            }
          }
          case JUSTIFICATION -> {
            if (dans(e.quand(), de, a)) {
              recues++;
              if (derniereDemande != null) {
                reponse.add(heures(derniereDemande, e.quand()));
              }
            }
            derniereDemande = null;
          }
          case CLOTURE -> {
            if (dans(e.quand(), de, a)) {
              Qualification q = qualification(e.contenu());
              c[1]++;
              if (q != null) {
                parQualification.merge(q, 1, Integer::sum);
                c[
                    switch (q) {
                      case LEGITIME -> 2;
                      case FAUX_POSITIF -> 3;
                      case INCIDENT_CONFIRME -> 4;
                    }]++;
                if (q == Qualification.INCIDENT_CONFIRME) {
                  RegleDetection r = catalogue.get(al.code());
                  incidents.add(
                      new RapportConformite.Incident(
                          al.code(),
                          r == null ? al.code() : r.getLibelle(),
                          al.gravite(),
                          al.sujet(),
                          al.service(),
                          al.evenement(),
                          e.quand(),
                          e.acteur(),
                          commentaire(e.contenu())));
                }
              }
              traitement.add(heures(ouverture, e.quand()));
            }
          }
          default -> {}
        }
      }
    }
    List<RapportConformite.LigneCode> lignes = new ArrayList<>();
    parCode.forEach(
        (code, c) -> {
          RegleDetection r = catalogue.get(code);
          lignes.add(
              new RapportConformite.LigneCode(
                  code,
                  r == null ? code : r.getLibelle(),
                  r == null ? null : r.getGraviteDefaut(),
                  c[0],
                  c[1],
                  c[2],
                  c[3],
                  c[4],
                  c[6]));
        });
    incidents.sort(
        (x, y) ->
            x.cloture().compareTo(y.cloture()) != 0
                ? x.cloture().compareTo(y.cloture())
                : x.code().compareTo(y.code()));

    List<RapportConformite.Volume> volumes =
        jdbc.query(
            "SELECT type_fichier, count(*), coalesce(sum(nb_lignes), 0), coalesce(sum(nb_rejets), 0),"
                + " count(*) FILTER (WHERE statut IN ('REFUSE', 'ECHEC'))"
                + " FROM lot_ingestion WHERE etablissement_id = ? AND recu_le >= ? AND recu_le < ?"
                + " GROUP BY type_fichier ORDER BY type_fichier",
            (rs, i) ->
                new RapportConformite.Volume(
                    rs.getString(1), rs.getInt(2), rs.getLong(3), rs.getLong(4), rs.getInt(5)),
            etab.getId(),
            Timestamp.from(de),
            Timestamp.from(a));
    RapportConformite.Executions executions =
        jdbc.queryForObject(
            "SELECT count(*), count(*) FILTER (WHERE statut = 'TERMINEE'),"
                + " count(*) FILTER (WHERE statut = 'ECHEC') FROM execution_detection"
                + " WHERE etablissement_id = ? AND debut >= ? AND debut < ?",
            (rs, i) -> new RapportConformite.Executions(rs.getInt(1), rs.getInt(2), rs.getInt(3)),
            etab.getId(),
            Timestamp.from(de),
            Timestamp.from(a));
    long[] entrees =
        jdbc.queryForObject(
            "SELECT count(*), count(*) FILTER (WHERE resultat = 'REFUS') FROM journal_audit_outil"
                + " WHERE etablissement_code = ? AND horodatage >= ? AND horodatage < ?",
            (rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)},
            etab.getCode(),
            Timestamp.from(de),
            Timestamp.from(a));
    JournalAuditService.Verification verification = journal.verifier();

    return new RapportConformite(
        etab.getCode(),
        etab.getNom(),
        fuseau,
        debut,
        fin,
        maintenant,
        u.nom(),
        libellePerimetre(perimetre),
        volumes,
        executions,
        nouvellesParGravite,
        parQualification,
        ouvertesDebut,
        ouvertesFin,
        delais(traitement),
        demandees,
        recues,
        relances,
        delais(reponse),
        lignes,
        incidents,
        new RapportConformite.Journal(
            entrees[0],
            entrees[1],
            verification.integre(),
            verification.entreesVerifiees(),
            verification.premiereRupture()));
  }

  /** Ouverte à l'instant t : créée avant t, et pas close d'après le dernier événement d'état. */
  private static boolean ouverteA(AlerteLue al, List<Evt> h, Instant t) {
    if (!al.creee().isBefore(t)) {
      return false;
    }
    boolean ouverte = true;
    for (Evt e : h) {
      if (!e.quand().isBefore(t)) {
        break;
      }
      if (e.type() == TypeEvenement.CLOTURE) {
        ouverte = false;
      } else if (e.type() == TypeEvenement.REOUVERTURE || e.type() == TypeEvenement.REDETECTION) {
        ouverte = true;
      }
    }
    return ouverte;
  }

  /** Qualification écrite en tête du commentaire de clôture : « [INCIDENT_CONFIRME] … ». */
  static Qualification qualification(String contenu) {
    if (contenu == null || !contenu.startsWith("[") || contenu.indexOf(']') < 0) {
      return null;
    }
    try {
      return Qualification.valueOf(contenu.substring(1, contenu.indexOf(']')));
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  static String commentaire(String contenu) {
    if (qualification(contenu) == null) {
      return contenu;
    }
    String reste = contenu.substring(contenu.indexOf(']') + 1).strip();
    return reste.isEmpty() ? null : reste;
  }

  static RapportConformite.Delais delais(List<Double> valeurs) {
    if (valeurs.isEmpty()) {
      return new RapportConformite.Delais(0, null, null);
    }
    List<Double> tries = new ArrayList<>(valeurs);
    Collections.sort(tries);
    int n = tries.size();
    double mediane = n % 2 == 1 ? tries.get(n / 2) : (tries.get(n / 2 - 1) + tries.get(n / 2)) / 2;
    // 90e centile, méthode du rang le plus proche.
    double p90 = tries.get((int) Math.ceil(0.9 * n) - 1);
    return new RapportConformite.Delais(n, arrondi(mediane), arrondi(p90));
  }

  private static String libellePerimetre(PerimetreAlertes p) {
    if (p.tout()) {
      return "Toutes les alertes (volets A et B)";
    }
    List<String> parties = new ArrayList<>();
    p.volets().stream().sorted().forEach(v -> parties.add("volet " + v));
    if (!p.codes().isEmpty()) {
      parties.add(String.join(", ", p.codes().stream().sorted().toList()));
    }
    return parties.isEmpty() ? "Aucune alerte" : "Alertes du " + String.join(" et ", parties);
  }

  private static boolean dans(Instant t, Instant de, Instant a) {
    return t != null && !t.isBefore(de) && t.isBefore(a);
  }

  private static double heures(Instant de, Instant a) {
    return Duration.between(de, a).toMinutes() / 60.0;
  }

  private static double arrondi(double v) {
    return Math.round(v * 10) / 10.0;
  }

  private static Instant instant(Timestamp t) {
    return t == null ? null : t.toInstant();
  }

  private static ZoneId fuseau(Etablissement etab) {
    try {
      return ZoneId.of(etab.getFuseau());
    } catch (RuntimeException e) {
      return ZoneId.of(EtablissementService.FUSEAU_DEFAUT);
    }
  }
}
