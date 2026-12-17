package sn.sentinelle.alerte;

/**
 * Actions du circuit de revue (docs/07 §3). {@link #REPONDRE} est réservée à la personne concernée
 * et passe par {@code /moi/alertes/{id}/justification} ; les autres par {@code
 * /alertes/{id}/transitions}.
 */
public enum ActionRevue {
  PRENDRE_EN_CHARGE,
  DEMANDER_JUSTIFICATION,
  RELANCER,
  CLORE,
  ROUVRIR,
  COMMENTER,
  ASSIGNER,
  REPONDRE
}
