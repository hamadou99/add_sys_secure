package sn.sentinelle.ingestion;

/** Manière de ranger le graphe d'un lot dans le magasin de faits (EF-ING-04). */
public enum ModeStockage {
  /** Référentiel : l'état des sujets du lot remplace l'état connu ({@code remplacerSujets}). */
  REMPLACEMENT,
  /** Événements : les triplets sont ajoutés ({@code ajouter}). */
  AJOUT
}
