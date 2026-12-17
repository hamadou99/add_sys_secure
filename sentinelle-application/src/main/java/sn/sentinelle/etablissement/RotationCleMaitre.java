package sn.sentinelle.etablissement;

import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import sn.sentinelle.journal.JournalAuditService;
import sn.sentinelle.journal.ResultatJournal;

/**
 * Rotation de la clé maître (L8.3, guide d'exploitation). L'exploitant met la nouvelle clé dans
 * {@code SENTINELLE_CLE_MAITRE}, l'ancienne dans {@code SENTINELLE_CLE_MAITRE_PRECEDENTE}, et
 * redémarre : au démarrage, chaque clé de pseudonymisation encore chiffrée par l'ancienne clé est
 * déchiffrée puis rechiffrée par la nouvelle, dans une seule transaction (tout ou rien). Les clés
 * de pseudonymisation elles-mêmes ne changent pas : les pseudonymes {@code HX-…} restent stables.
 * Une fois l'application redémarrée, l'exploitant retire {@code SENTINELLE_CLE_MAITRE_PRECEDENTE}.
 * Le bilan est journalisé ({@code ROTATION_CLE_MAITRE}, sans aucune clé).
 */
@Component
public class RotationCleMaitre implements ApplicationRunner {

  static final String ACTION = "ROTATION_CLE_MAITRE";
  private static final Logger LOG = LoggerFactory.getLogger(RotationCleMaitre.class);

  private final EtablissementRepository etablissements;
  private final ChiffrementCles chiffrement;
  private final JournalAuditService journal;
  private final String clePrecedente;

  public RotationCleMaitre(
      EtablissementRepository etablissements,
      ChiffrementCles chiffrement,
      JournalAuditService journal,
      @Value("${sentinelle.cle-maitre-precedente:}") String clePrecedente) {
    this.etablissements = etablissements;
    this.chiffrement = chiffrement;
    this.journal = journal;
    this.clePrecedente = clePrecedente;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (clePrecedente == null || clePrecedente.isBlank()) {
      return;
    }
    int rechiffrees =
        executer(new ChiffrementCles(ChiffrementCles.decoderCleMaitre(clePrecedente)));
    journal.ecrire(
        "exploitation",
        null,
        ACTION,
        rechiffrees + " clé(s) de pseudonymisation rechiffrée(s)",
        null,
        ResultatJournal.SUCCES);
    LOG.info(
        "Master key rotation: {} key(s) re-encrypted; remove SENTINELLE_CLE_MAITRE_PRECEDENTE",
        rechiffrees);
  }

  /**
   * Rechiffre par la clé courante les clés encore chiffrées par {@code ancienne}.
   *
   * @return nombre de clés rechiffrées (les clés déjà chiffrées par la clé courante sont laissées)
   * @throws IllegalStateException si une clé ne se déchiffre ni par l'une ni par l'autre : le
   *     démarrage échoue, rien n'est modifié
   */
  int executer(ChiffrementCles ancienne) {
    int n = 0;
    for (Etablissement etab : etablissements.findAll()) {
      byte[] chiffree = etab.getClePseudoChiffree();
      if (dechiffrable(chiffrement, chiffree, etab.getCode())) {
        continue;
      }
      byte[] clair;
      try {
        clair = ancienne.dechiffrer(chiffree, etab.getCode());
      } catch (IllegalStateException e) {
        throw new IllegalStateException(
            "Clé de l'établissement "
                + etab.getCode()
                + " indéchiffrable par la clé maître courante comme par la précédente.",
            e);
      }
      etab.rechiffrer(chiffrement.chiffrer(clair, etab.getCode()));
      Arrays.fill(clair, (byte) 0);
      etablissements.save(etab);
      n++;
    }
    return n;
  }

  private static boolean dechiffrable(ChiffrementCles c, byte[] donnee, String code) {
    try {
      Arrays.fill(c.dechiffrer(donnee, code), (byte) 0);
      return true;
    } catch (IllegalStateException e) {
      return false;
    }
  }
}
