package sn.sentinelle.alerte;

/** Événements du cycle de vie d'une alerte ({@code evenement_alerte.type}). */
public enum TypeEvenement {
  CREATION,
  REDETECTION,
  PRISE_EN_CHARGE,
  ASSIGNATION,
  DEMANDE_JUSTIFICATION,
  JUSTIFICATION,
  RELANCE,
  CLOTURE,
  REOUVERTURE,
  COMMENTAIRE
}
