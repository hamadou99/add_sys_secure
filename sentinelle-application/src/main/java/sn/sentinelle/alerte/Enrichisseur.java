package sn.sentinelle.alerte;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.apache.jena.rdf.model.Literal;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import sn.sentinelle.semantique.DefinitionDetection;
import sn.sentinelle.semantique.ResultatDetection;

/**
 * Enrichit une ligne de résultat avec ce que le graphe d'exécution sait (docs/05 §2) : nom ({@code
 * foaf:name}) et service ({@code hao:membreDe/rdfs:label}) de la personne, identifiant source
 * ({@code hao:identifiantSource}) et type ({@code rdf:type}) du sujet ; construit la preuve
 * (EF-DET-04) : variables, libellés résolus, requête (code, fichier, version).
 */
final class Enrichisseur {

  static final String HAO = "https://example.org/healthaccessonto#";
  private static final Property FOAF_NAME =
      ResourceFactory.createProperty("http://xmlns.com/foaf/0.1/", "name");
  private static final Property MEMBRE_DE = ResourceFactory.createProperty(HAO, "membreDe");
  private static final Property IDENTIFIANT_SOURCE =
      ResourceFactory.createProperty(HAO, "identifiantSource");

  private final Model modele;

  Enrichisseur(Model modele) {
    this.modele = modele;
  }

  Constat constat(
      DefinitionDetection detection, ResultatDetection resultat, Map<String, Object> parametres) {
    String personne = resultat.personne();
    if (personne == null && typeSujet(resultat.sujet()) == TypeSujet.PERSONNE) {
      personne = resultat.sujet();
    }
    return new Constat(
        typeSujet(resultat.sujet()),
        identifiantSource(resultat.sujet()),
        personne,
        personne == null ? null : texte(modele.getResource(personne), FOAF_NAME).orElse(null),
        personne == null ? null : service(personne).orElse(null),
        resultat.horodatage(),
        resultat.details(),
        preuve(detection, resultat, parametres));
  }

  /** Type du sujet d'après son {@code rdf:type} ; à défaut, d'après le segment de son IRI. */
  TypeSujet typeSujet(String iri) {
    Resource sujet = modele.getResource(iri);
    if (aPourType(sujet, "DemandeAcces")) {
      return TypeSujet.ACCES;
    }
    if (aPourType(sujet, "SessionPrivilegiee")) {
      return TypeSujet.SESSION;
    }
    if (aPourType(sujet, "Compte") || aPourType(sujet, "ComptePrivilegie")) {
      return TypeSujet.COMPTE;
    }
    if (aPourType(sujet, "Personne")) {
      return TypeSujet.PERSONNE;
    }
    if (iri.contains("/acces/")) {
      return TypeSujet.ACCES;
    }
    if (iri.contains("/session/")) {
      return TypeSujet.SESSION;
    }
    if (iri.contains("/compte/")) {
      return TypeSujet.COMPTE;
    }
    return TypeSujet.PERSONNE;
  }

  /** {@code hao:identifiantSource}, sinon le dernier segment de l'IRI, décodé. */
  String identifiantSource(String iri) {
    return texte(modele.getResource(iri), IDENTIFIANT_SOURCE)
        .orElseGet(
            () ->
                URLDecoder.decode(
                    iri.substring(Math.max(iri.lastIndexOf('/'), iri.lastIndexOf('#')) + 1),
                    StandardCharsets.UTF_8));
  }

  private Optional<String> service(String personne) {
    Statement membre = modele.getResource(personne).getProperty(MEMBRE_DE);
    if (membre == null || !membre.getObject().isResource()) {
      return Optional.empty();
    }
    Resource service = membre.getResource();
    return libelle(service)
        .or(() -> Optional.ofNullable(service.getURI()).map(this::identifiantSource));
  }

  /** Libellé lisible : {@code rdfs:label} (en français de préférence) ou {@code foaf:name}. */
  Optional<String> libelle(Resource ressource) {
    Statement fr = ressource.getProperty(RDFS.label, "fr");
    if (fr != null) {
      return Optional.of(fr.getString());
    }
    return texte(ressource, RDFS.label).or(() -> texte(ressource, FOAF_NAME));
  }

  private boolean aPourType(Resource sujet, String classe) {
    return modele.contains(sujet, RDF.type, modele.getResource(HAO + classe));
  }

  private static Optional<String> texte(Resource ressource, Property propriete) {
    Statement s = ressource.getProperty(propriete);
    return s != null && s.getObject().isLiteral()
        ? Optional.of(s.getLiteral().getLexicalForm())
        : Optional.empty();
  }

  private Map<String, Object> preuve(
      DefinitionDetection detection, ResultatDetection resultat, Map<String, Object> parametres) {
    Map<String, Object> variables = new LinkedHashMap<>();
    for (Map.Entry<String, RDFNode> v : resultat.variables().entrySet()) {
      Map<String, Object> valeur = new LinkedHashMap<>();
      RDFNode noeud = v.getValue();
      if (noeud.isURIResource()) {
        valeur.put("type", "iri");
        valeur.put("valeur", noeud.asResource().getURI());
        libelle(noeud.asResource()).ifPresent(l -> valeur.put("libelle", l));
      } else if (noeud.isLiteral()) {
        Literal l = noeud.asLiteral();
        valeur.put("type", "litteral");
        valeur.put("valeur", l.getLexicalForm());
        if (l.getDatatypeURI() != null) {
          valeur.put("typeDonnee", l.getDatatypeURI());
        }
      } else {
        valeur.put("type", "anonyme");
        valeur.put("valeur", noeud.toString());
      }
      variables.put(v.getKey(), valeur);
    }
    Map<String, Object> preuve = new LinkedHashMap<>();
    preuve.put("code", detection.code());
    preuve.put("fichier", detection.fichier());
    preuve.put("versionRequete", detection.sha256());
    preuve.put("parametres", parametres);
    preuve.put("variables", variables);
    return preuve;
  }
}
