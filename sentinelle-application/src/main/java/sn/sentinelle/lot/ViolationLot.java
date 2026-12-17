package sn.sentinelle.lot;

/** Violation SHACL du rapport de qualité d'un lot ({@code lot_ingestion.rapport_qualite}). */
public record ViolationLot(String noeud, String chemin, String message, String severite) {}
