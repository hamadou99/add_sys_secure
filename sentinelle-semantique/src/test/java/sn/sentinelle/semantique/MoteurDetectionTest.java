package sn.sentinelle.semantique;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** L1.4 : exécution paramétrée d'une détection et contrat de sortie. */
class MoteurDetectionTest {

  private static Model modele;
  private final MoteurDetection moteur = new MoteurDetection();

  @BeforeAll
  static void preparer() {
    modele = JeuCours.prepare();
  }

  @Test
  void produitDesResultatsCompletsAvecLHorodatageEnUtc() {
    List<ResultatDetection> b06 =
        moteur.executer(JeuCours.actifs().detection("B06"), modele, JeuCours.PARAMETRES);

    assertThat(b06).hasSize(1);
    ResultatDetection r = b06.get(0);
    assertThat(r.code()).isEqualTo("B06");
    assertThat(r.sujet()).isEqualTo(JeuCours.PREFIXE + "ses_02");
    assertThat(r.horodatage()).isEqualTo(Instant.parse("2026-11-12T22:00:00Z"));
    assertThat(r.details()).contains("330");
    assertThat(r.variables()).containsKeys("sujet", "details");
  }

  @Test
  void lesParametresSontLiesParLeMoteur() {
    DefinitionDetection a06 = JeuCours.actifs().detection("A06");
    assertThat(moteur.executer(a06, modele, JeuCours.PARAMETRES)).isEmpty();

    Map<String, RDFNode> seuilBas = Map.of("seuil", JeuCours.entier(0));
    List<ResultatDetection> resultats = moteur.executer(a06, modele, seuilBas);
    assertThat(resultats).isNotEmpty();
    assertThat(resultats).allSatisfy(r -> assertThat(r.personne()).isEqualTo(r.sujet()));
    assertThat(resultats).allSatisfy(r -> assertThat(r.details()).contains("seuil : 0"));
  }

  @Test
  void refuseUnResultatSansSujetOuSansDetails() {
    Model vide = ModelFactory.createDefaultModel();
    assertThatThrownBy(() -> executer("SELECT ?sujet ?details { BIND(\"x\" AS ?details) }", vide))
        .isInstanceOf(SemantiqueException.class)
        .hasMessageContaining("?sujet");
    assertThatThrownBy(() -> executer("SELECT ?sujet ?details { BIND(<urn:s> AS ?sujet) }", vide))
        .isInstanceOf(SemantiqueException.class)
        .hasMessageContaining("?details");
    assertThatThrownBy(
            () ->
                executer(
                    "SELECT ?sujet ?details { BIND(\"s\" AS ?sujet) BIND(\"x\" AS ?details) }",
                    vide))
        .isInstanceOf(SemantiqueException.class)
        .hasMessageContaining("?sujet");
  }

  @Test
  void refuseUnePersonneOuUnHorodatageHorsContrat() {
    Model vide = ModelFactory.createDefaultModel();
    String base = "SELECT * { BIND(<urn:s> AS ?sujet) BIND(\"x\" AS ?details) %s }";
    assertThatThrownBy(() -> executer(base.formatted("BIND(\"p\" AS ?personne)"), vide))
        .hasMessageContaining("?personne");
    assertThatThrownBy(() -> executer(base.formatted("BIND(\"hier\" AS ?horodatage)"), vide))
        .hasMessageContaining("xsd:dateTime");
    assertThatThrownBy(
            () ->
                executer(
                    base.formatted(
                        "BIND(\"2026-13-45T00:00:00\"^^<http://www.w3.org/2001/XMLSchema#dateTime>"
                            + " AS ?horodatage)"),
                    vide))
        .hasMessageContaining("illisible");
  }

  @Test
  void accepteUnHorodatageAvecFuseauEtUnePersonneAbsente() {
    List<ResultatDetection> r =
        executer(
            "SELECT * { BIND(<urn:s> AS ?sujet) BIND(\"x\" AS ?details)"
                + " BIND(\"2026-12-01T10:00:00+02:00\"^^<http://www.w3.org/2001/XMLSchema#dateTime>"
                + " AS ?horodatage) }",
            ModelFactory.createDefaultModel());
    assertThat(r.get(0).horodatage()).isEqualTo(Instant.parse("2026-12-01T08:00:00Z"));
    assertThat(r.get(0).personne()).isNull();
  }

  private List<ResultatDetection> executer(String requete, Model donnees) {
    DefinitionDetection d =
        new DefinitionDetection(
            "Z99", "Test", Gravite.FAIBLE, "Z99-test.rq", requete, "", Set.of());
    return moteur.executer(d, donnees, Map.of());
  }
}
