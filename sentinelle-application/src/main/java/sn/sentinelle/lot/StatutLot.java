package sn.sentinelle.lot;

/** Statut d'un lot ({@code lot_ingestion.statut}, docs/04 §6). */
public enum StatutLot {
  RECU,
  EN_COURS,
  IMPORTE,
  IMPORTE_AVEC_REJETS,
  REFUSE,
  ECHEC;

  /** Un fichier identique déjà accepté, ou en cours, rend un nouveau dépôt inutile (409). */
  public boolean bloqueUnNouveauDepot() {
    return this != REFUSE && this != ECHEC;
  }
}
