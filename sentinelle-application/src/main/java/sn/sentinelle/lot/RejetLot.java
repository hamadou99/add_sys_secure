package sn.sentinelle.lot;

/**
 * Rejet conservé dans {@code lot_ingestion.rejets}. La ligne {@code 0} désigne le fichier entier :
 * motif d'un refus en bloc, avertissement de conversion FHIR ou erreur technique.
 */
public record RejetLot(long ligne, String motif) {}
