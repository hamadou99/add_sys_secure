package sn.sentinelle.ingestion;

import java.util.Map;

/**
 * Ligne lue dans un fichier pivot, avant validation.
 *
 * @param numero numéro de la ligne dans le fichier (l'en-tête est la ligne 1)
 * @param valeurs valeur de chaque colonne de l'en-tête présente sur la ligne
 * @param nbChamps nombre de champs lus sur la ligne
 */
public record LigneBrute(long numero, Map<String, String> valeurs, int nbChamps) {

  /** Valeur d'une colonne ; {@code null} si elle est absente ou vide (valeur absente du pivot). */
  public String valeur(String colonne) {
    String v = valeurs.get(colonne);
    return v == null || v.isEmpty() ? null : v;
  }
}
