package sn.sentinelle.semantique;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.net.URISyntaxException;
import java.net.URL;
import org.junit.jupiter.api.Test;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.util.SimpleIRIMapper;

/**
 * L1.2 : la TBox (ontologie + extension, telles que copiées dans le classpath) est cohérente et
 * toutes ses classes sont satisfiables. HermiT n'est qu'une dépendance de test (ADR-001).
 */
class OntologyConsistencyTest {

  private static final String HAO = "https://example.org/healthaccessonto";

  @Test
  void laTBoxEstCoherenteEtToutesSesClassesSontSatisfiables() throws Exception {
    OWLOntology extension = chargerTBox(OWLManager.createOWLOntologyManager());
    assertThat(extension.importsClosure()).hasSize(2);

    OWLReasoner hermit = new ReasonerFactory().createReasoner(extension);
    try {
      assertThat(hermit.isConsistent()).isTrue();
      assertThat(hermit.getUnsatisfiableClasses().getEntitiesMinusBottom()).isEmpty();
    } finally {
      hermit.dispose();
    }
  }

  @Test
  void leTestDetecteUneClasseInsatisfiable() throws Exception {
    OWLOntologyManager gestionnaire = OWLManager.createOWLOntologyManager();
    OWLOntology extension = chargerTBox(gestionnaire);
    OWLDataFactory f = gestionnaire.getOWLDataFactory();
    OWLClass hybride = f.getOWLClass(IRI.create(HAO + "#TestHybride"));
    // DossierPatient et ElementDeDonnees sont disjointes dans l'ontologie.
    gestionnaire.addAxiom(
        extension,
        f.getOWLSubClassOfAxiom(hybride, f.getOWLClass(IRI.create(HAO + "#DossierPatient"))));
    gestionnaire.addAxiom(
        extension,
        f.getOWLSubClassOfAxiom(hybride, f.getOWLClass(IRI.create(HAO + "#ElementDeDonnees"))));

    OWLReasoner hermit = new ReasonerFactory().createReasoner(extension);
    try {
      assertThat(hermit.getUnsatisfiableClasses().getEntitiesMinusBottom()).contains(hybride);
    } finally {
      hermit.dispose();
    }
  }

  /** Charge l'extension ; son import de l'ontologie de base est résolu vers le classpath. */
  private static OWLOntology chargerTBox(OWLOntologyManager gestionnaire) throws Exception {
    gestionnaire
        .getIRIMappers()
        .add(new SimpleIRIMapper(IRI.create(HAO), IRI.create(fichier("healthaccessonto.ttl"))));
    return gestionnaire.loadOntologyFromOntologyDocument(fichier("sentinelle-ext.ttl"));
  }

  private static File fichier(String nom) throws URISyntaxException {
    URL url =
        OntologyConsistencyTest.class
            .getClassLoader()
            .getResource(ActifsSemantiques.RACINE_CLASSPATH + nom);
    assertThat(url).as(nom).isNotNull();
    return new File(url.toURI());
  }
}
