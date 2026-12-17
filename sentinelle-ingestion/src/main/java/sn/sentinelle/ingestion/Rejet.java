package sn.sentinelle.ingestion;

/**
 * Ligne rejetée et son motif en français (EF-ING-03).
 *
 * @param ligne numéro de la ligne dans le fichier (l'en-tête est la ligne 1)
 * @param motif explication destinée au rapport du lot
 */
public record Rejet(long ligne, String motif) {}
