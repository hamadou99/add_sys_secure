package sn.sentinelle.semantique;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.jena.rdf.model.RDFNode;

/**
 * Résultat d'une consultation : colonnes de la projection et lignes dans le même ordre.
 *
 * @param colonnes noms des variables projetées
 * @param lignes une liste de valeurs par ligne ; {@code null} pour une variable non liée
 */
public record Tableau(List<String> colonnes, List<List<RDFNode>> lignes) {

  public Tableau {
    colonnes = List.copyOf(colonnes);
    List<List<RDFNode>> copie = new ArrayList<>(lignes.size());
    for (List<RDFNode> ligne : lignes) {
      copie.add(Collections.unmodifiableList(new ArrayList<>(ligne)));
    }
    lignes = Collections.unmodifiableList(copie);
  }
}
