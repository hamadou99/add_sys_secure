package sn.sentinelle.conformite;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import sn.sentinelle.alerte.Qualification;
import sn.sentinelle.semantique.Gravite;

/**
 * Contenu du rapport de conformité (EF-CON-06), calculé par {@link RapportConformiteService} et mis
 * en page par {@link RapportConformiteHtml}. Les alertes sont limitées au périmètre du lecteur.
 *
 * @param debut premier jour inclus
 * @param fin dernier jour inclus
 * @param perimetre libellé du périmètre (« volets A et B », « volet A »…)
 * @param volumes lots reçus pendant la période, par type de fichier
 * @param nouvellesParGravite alertes créées pendant la période (ou rouvertes par une détection)
 * @param clotureesParQualification clôtures pendant la période
 * @param ouvertesAuDebut alertes ouvertes au premier instant de la période
 * @param ouvertesALaFin alertes ouvertes au dernier instant de la période
 * @param delaiTraitement délais (heures) entre la détection et la clôture, clôtures de la période
 * @param delaiReponse délais (heures) entre une demande de justification et la réponse
 */
public record RapportConformite(
    String etablissementCode,
    String etablissementNom,
    ZoneId fuseau,
    LocalDate debut,
    LocalDate fin,
    Instant genereLe,
    String generePar,
    String perimetre,
    List<Volume> volumes,
    Executions executions,
    Map<Gravite, Integer> nouvellesParGravite,
    Map<Qualification, Integer> clotureesParQualification,
    int ouvertesAuDebut,
    int ouvertesALaFin,
    Delais delaiTraitement,
    int justificationsDemandees,
    int justificationsRecues,
    int relances,
    Delais delaiReponse,
    List<LigneCode> parCode,
    List<Incident> incidents,
    Journal journal) {

  public int nouvelles() {
    return nouvellesParGravite.values().stream().mapToInt(Integer::intValue).sum();
  }

  public int cloturees() {
    return clotureesParQualification.values().stream().mapToInt(Integer::intValue).sum();
  }

  /** Lots d'un type : nombre, lignes lues, lignes rejetées, lots refusés ou en échec. */
  public record Volume(String type, int lots, long lignes, long rejets, int refuses) {}

  public record Executions(int total, int terminees, int echecs) {}

  /**
   * @param n nombre de mesures
   * @param medianeHeures médiane ({@code null} sans mesure)
   * @param p90Heures 90e centile ({@code null} sans mesure)
   */
  public record Delais(int n, Double medianeHeures, Double p90Heures) {}

  public record LigneCode(
      String code,
      String libelle,
      Gravite gravite,
      int nouvelles,
      int cloturees,
      int legitimes,
      int fauxPositifs,
      int incidents,
      int ouvertesALaFin) {}

  /**
   * Incident confirmé pendant la période. Sans nom de personne ni pseudonyme de patient : le détail
   * se consulte dans Sentinelle (accès journalisé).
   *
   * @param sujet identifiant source du sujet (accès, compte, session ou personne)
   * @param commentaire commentaire de clôture (obligatoire pour un incident)
   */
  public record Incident(
      String code,
      String libelle,
      Gravite gravite,
      String sujet,
      String service,
      Instant evenement,
      Instant cloture,
      String cloturePar,
      String commentaire) {}

  /**
   * @param entreesPeriode entrées du journal d'audit de l'outil pour l'établissement
   * @param refusPeriode dont refus d'accès
   * @param integre résultat de la vérification de toute la chaîne
   * @param entreesVerifiees nombre d'entrées recalculées
   */
  public record Journal(
      long entreesPeriode,
      long refusPeriode,
      boolean integre,
      long entreesVerifiees,
      Long premiereRupture) {}
}
