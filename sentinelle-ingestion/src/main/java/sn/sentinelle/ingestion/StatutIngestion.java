package sn.sentinelle.ingestion;

/**
 * Issue du traitement d'un fichier (valeurs de {@code lot_ingestion.statut}, {@code docs/04} §6).
 */
public enum StatutIngestion {
  /** Toutes les lignes sont valides. */
  IMPORTE,
  /** Des lignes sont rejetées, dans la limite du seuil : les lignes valides sont importées. */
  IMPORTE_AVEC_REJETS,
  /** Fichier refusé en bloc : en-têtes, encodage ou taux de rejet au-delà du seuil. */
  REFUSE
}
