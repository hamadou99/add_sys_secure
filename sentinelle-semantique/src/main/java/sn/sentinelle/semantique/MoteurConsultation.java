package sn.sentinelle.semantique;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.jena.query.ParameterizedSparqlString;
import org.apache.jena.query.QueryExecution;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.query.ResultSet;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.RDFNode;

/** Exécute une consultation paramétrée {@code ontology/consultations/*.rq} (L1.5). */
public final class MoteurConsultation {

  /**
   * Exécute la consultation.
   *
   * @param consultation consultation à exécuter
   * @param modele modèle d'exécution, après application des règles
   * @param parametres valeurs liées aux variables de même nom ({@code patient}, {@code dossier})
   * @throws SemantiqueException si un paramètre attendu par la consultation manque
   */
  public Tableau executer(
      DefinitionConsultation consultation, Model modele, Map<String, RDFNode> parametres) {
    for (String attendu : consultation.parametres()) {
      if (!parametres.containsKey(attendu)) {
        throw new SemantiqueException(
            "Consultation " + consultation.code() + " : paramètre ?" + attendu + " manquant");
      }
    }
    ParameterizedSparqlString requete = new ParameterizedSparqlString(consultation.requete());
    parametres.forEach(requete::setParam);
    try (QueryExecution execution = QueryExecution.create(requete.asQuery(), modele)) {
      ResultSet resultat = execution.execSelect();
      List<String> colonnes = resultat.getResultVars();
      List<List<RDFNode>> lignes = new ArrayList<>();
      while (resultat.hasNext()) {
        QuerySolution solution = resultat.next();
        List<RDFNode> ligne = new ArrayList<>(colonnes.size());
        for (String colonne : colonnes) {
          ligne.add(solution.get(colonne));
        }
        lignes.add(ligne);
      }
      return new Tableau(colonnes, lignes);
    }
  }
}
