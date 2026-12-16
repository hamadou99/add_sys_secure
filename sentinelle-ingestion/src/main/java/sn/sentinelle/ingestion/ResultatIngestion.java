package sn.sentinelle.ingestion;

import java.util.List;
import org.apache.jena.rdf.model.Model;

/**
 * Résultat du traitement d'un fichier pivot.
 *
 * @param type type du fichier
 * @param nbLignes nombre de lignes de données lues (en-tête exclu)
 * @param rejets lignes rejetées et motifs, par numéro de ligne croissant
 * @param statut issue du traitement
 * @param motifRefus motif du refus en bloc, {@code null} si le fichier n'est pas refusé
 * @param modele graphe des lignes valides (vide si le fichier est refusé)
 */
public record ResultatIngestion(
    TypeFichier type,
    int nbLignes,
    List<Rejet> rejets,
    StatutIngestion statut,
    String motifRefus,
    Model modele) {

  public int nbRejets() {
    return rejets.size();
  }

  public long nbTriplets() {
    return modele.size();
  }
}
