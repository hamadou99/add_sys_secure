package sn.sentinelle.semantique;

import java.nio.file.Path;
import java.util.Map;
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.riot.RDFDataMgr;

/** Jeu doré « cours » ({@code data/reference}) et ses paramètres, alignés sur l'oracle Python. */
final class JeuCours {

  static final String PREFIXE = "https://example.org/healthaccessonto/data#";
  static final String HAO = "https://example.org/healthaccessonto#";

  /** Paramètres du jeu « cours » dans {@code tools/verifier_reference.py} (sans fuseau). */
  static final Map<String, RDFNode> PARAMETRES =
      Map.of(
          "seuil", entier(50),
          "dateReference", dateTime("2026-12-01T00:00:00"),
          "dateLimite", dateTime("2026-09-02T00:00:00"));

  private static ActifsSemantiques actifs;

  private JeuCours() {}

  static synchronized ActifsSemantiques actifs() {
    if (actifs == null) {
      actifs = ActifsSemantiques.charger();
    }
    return actifs;
  }

  /** Faits du jeu « cours », sans TBox ni inférence. */
  static Model faits() {
    Model faits = ModelFactory.createDefaultModel();
    Path racine = Path.of("..", "data", "reference");
    RDFDataMgr.read(faits, racine.resolve("healthaccessonto-data.ttl").toString());
    RDFDataMgr.read(faits, racine.resolve("roles-incompatibles.ttl").toString());
    return faits;
  }

  /** TBox ∪ faits enrichis des durées de session, règles appliquées. */
  static Model prepare() {
    Model faits = faits();
    DureeSessionEnricher.enrichir(faits);
    Model modele = actifs().modeleExecution(faits);
    new MoteurRegles(actifs()).appliquer(modele);
    return modele;
  }

  static RDFNode entier(long valeur) {
    return ResourceFactory.createTypedLiteral(Long.toString(valeur), XSDDatatype.XSDinteger);
  }

  static RDFNode dateTime(String lexical) {
    return ResourceFactory.createTypedLiteral(lexical, XSDDatatype.XSDdateTime);
  }

  static RDFNode iri(String local) {
    return ResourceFactory.createResource(PREFIXE + local);
  }
}
