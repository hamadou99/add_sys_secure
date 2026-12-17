package sn.sentinelle.detection;

import java.util.Map;

/**
 * Rapport d'une exécution (EF-DET-07), stocké en JSON dans {@code execution_detection.rapport}.
 *
 * @param triplets taille du modèle d'exécution après application des règles
 * @param dureesMs durée de chaque étape en millisecondes, dans l'ordre d'exécution
 * @param alertesParCode alertes nouvelles et existantes par code de détection
 * @param erreur message d'erreur d'une exécution en échec, sinon {@code null}
 */
public record RapportExecution(
    Long triplets,
    Map<String, Long> dureesMs,
    Map<String, CompteurAlertes> alertesParCode,
    String erreur) {

  /**
   * @param nouvelles alertes créées (ou rouvertes, EF-DET-03) par cette exécution
   * @param existantes alertes déjà connues, détectées de nouveau
   */
  public record CompteurAlertes(int nouvelles, int existantes) {}
}
