package sn.sentinelle.semantique;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.query.ParameterizedSparqlString;
import org.apache.jena.query.QueryExecution;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.query.ResultSet;
import org.apache.jena.rdf.model.Literal;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.RDFNode;

/**
 * Exécute une détection {@code ontology/detections/*.rq} sur un modèle déjà enrichi par les règles
 * (L1.4). Les paramètres ({@code seuil}, {@code dateReference}, {@code dateLimite}) sont liés par
 * {@link ParameterizedSparqlString} ; la requête du fichier n'est pas modifiée autrement.
 */
public final class MoteurDetection {

  /**
   * Exécute la détection et transforme chaque ligne en {@link ResultatDetection}.
   *
   * @param detection détection à exécuter
   * @param modele modèle d'exécution, après application des règles
   * @param parametres valeurs liées aux variables de même nom
   * @throws SemantiqueException si une ligne n'a pas de {@code ?sujet} IRI ou de {@code ?details}
   */
  public List<ResultatDetection> executer(
      DefinitionDetection detection, Model modele, Map<String, RDFNode> parametres) {
    ParameterizedSparqlString requete = new ParameterizedSparqlString(detection.requete());
    parametres.forEach(requete::setParam);
    List<ResultatDetection> resultats = new ArrayList<>();
    try (QueryExecution execution = QueryExecution.create(requete.asQuery(), modele)) {
      ResultSet lignes = execution.execSelect();
      List<String> variables = lignes.getResultVars();
      while (lignes.hasNext()) {
        resultats.add(convertir(detection.code(), variables, lignes.next()));
      }
    }
    return List.copyOf(resultats);
  }

  private static ResultatDetection convertir(String code, List<String> noms, QuerySolution ligne) {
    RDFNode sujet = ligne.get("sujet");
    if (sujet == null || !sujet.isURIResource()) {
      throw new SemantiqueException("Détection " + code + " : résultat sans ?sujet IRI");
    }
    RDFNode details = ligne.get("details");
    if (details == null || !details.isLiteral()) {
      throw new SemantiqueException(
          "Détection " + code + " : résultat sans ?details pour " + sujet);
    }
    RDFNode personne = ligne.get("personne");
    if (personne != null && !personne.isURIResource()) {
      throw new SemantiqueException("Détection " + code + " : ?personne n'est pas un IRI");
    }
    Map<String, RDFNode> variables = new LinkedHashMap<>();
    for (String nom : noms) {
      RDFNode valeur = ligne.get(nom);
      if (valeur != null) {
        variables.put(nom, valeur);
      }
    }
    return new ResultatDetection(
        code,
        sujet.asResource().getURI(),
        personne == null ? null : personne.asResource().getURI(),
        instant("Détection " + code, ligne.get("horodatage")),
        details.asLiteral().getLexicalForm(),
        variables);
  }

  /** {@code xsd:dateTime} vers {@link Instant} ; sans fuseau, la valeur est lue en UTC. */
  static Instant instant(String contexte, RDFNode valeur) {
    if (valeur == null) {
      return null;
    }
    if (!valeur.isLiteral()
        || !XSDDatatype.XSDdateTime.getURI().equals(valeur.asLiteral().getDatatypeURI())) {
      throw new SemantiqueException(
          contexte + " : valeur qui n'est pas un xsd:dateTime (" + valeur + ")");
    }
    Literal litteral = valeur.asLiteral();
    try {
      TemporalAccessor t =
          DateTimeFormatter.ISO_DATE_TIME.parseBest(
              litteral.getLexicalForm(), OffsetDateTime::from, LocalDateTime::from);
      return t instanceof OffsetDateTime odt
          ? odt.toInstant()
          : ((LocalDateTime) t).toInstant(ZoneOffset.UTC);
    } catch (DateTimeParseException e) {
      throw new SemantiqueException(contexte + " : date illisible " + litteral.getLexicalForm(), e);
    }
  }
}
