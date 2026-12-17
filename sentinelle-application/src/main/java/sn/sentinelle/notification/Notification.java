package sn.sentinelle.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Événements qui donnent lieu à un courriel (EF-REV-07, L7.1). Publiés dans la transaction qui
 * change l'alerte ; le courriel part après sa validation ({@link NotificationService}).
 */
public sealed interface Notification {

  /** Code de l'établissement concerné. */
  String etablissement();

  /**
   * Une justification est demandée (ou redemandée) à la personne concernée par une alerte.
   *
   * @param personneIri IRI de la personne concernée
   * @param horodatageEvenement date de l'événement en cause (peut être absente)
   * @param relance vrai pour une relance
   */
  record JustificationDemandee(
      UUID alerteId,
      String etablissement,
      String personneIri,
      Instant horodatageEvenement,
      boolean relance)
      implements Notification {}

  /**
   * Alertes CRITIQUES nouvelles ou rouvertes par une exécution, pour un code de détection.
   *
   * @param alertes alertes concernées et leur assignation
   */
  record AlertesCritiques(
      String etablissement, String code, String libelle, List<AlerteAssignee> alertes)
      implements Notification {

    public AlertesCritiques {
      alertes = List.copyOf(alertes);
    }
  }

  /**
   * @param assigneeA utilisateur assigné ({@code null} si aucun)
   */
  record AlerteAssignee(UUID id, String assigneeA) {}
}
