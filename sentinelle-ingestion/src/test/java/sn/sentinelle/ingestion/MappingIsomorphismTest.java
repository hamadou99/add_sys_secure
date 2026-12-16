package sn.sentinelle.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.RDFDataMgr;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L2.5 : le graphe Java de {@code data/samples/pivot}, ingéré fichier par fichier, est isomorphe au
 * Turtle produit par {@code tools/pivot_vers_rdf.py} (versionné dans {@code
 * src/test/resources/reference}, contrôlé par l'oracle et régénéré par le profil Maven {@code
 * regenerer-reference}).
 */
class MappingIsomorphismTest {

  static final Path REFERENCE =
      Path.of("src", "test", "resources", "reference", "echantillon-demo.ttl");

  @Test
  @DisplayName("EF-ING-04 graphe Java isomorphe au graphe du script Python de référence")
  void grapheIsomorpheAuScriptPython() {
    JeuPivot.Ingestion ingestion = JeuPivot.ingerer(JeuPivot.ECHANTILLON);
    ingestion
        .resultats()
        .values()
        .forEach(
            r ->
                assertThat(r.statut())
                    .as("statut de %s : %s", r.type(), r.rejets())
                    .isEqualTo(StatutIngestion.IMPORTE));
    Model python = ModelFactory.createDefaultModel();
    RDFDataMgr.read(python, REFERENCE.toString());

    Model java = ingestion.faits();
    assertThat(java.size()).isEqualTo(python.size());
    assertThat(java.isIsomorphicWith(python))
        .as(
            "différence Java − Python : %s ; Python − Java : %s",
            diff(java, python), diff(python, java))
        .isTrue();
  }

  @Test
  @DisplayName("EF-ING-04 réimporter le jeu ne crée aucun doublon (IRI déterministes)")
  void reimportIdempotent() {
    Model une = JeuPivot.ingerer(JeuPivot.ECHANTILLON).faits();
    Model deux = JeuPivot.ingerer(JeuPivot.ECHANTILLON).faits();
    assertThat(une.isIsomorphicWith(deux)).isTrue();
  }

  private static String diff(Model a, Model b) {
    return a.difference(b).listStatements().toList().stream().limit(10).toList().toString();
  }
}
