package sn.sentinelle.semantique;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** L1.7 : magasin TDB2, un graphe nommé par établissement. */
class MagasinFaitsTest {

  private static final Property NOM = ModelFactory.createDefaultModel().createProperty("urn:nom");
  private static final Property ROLE = ModelFactory.createDefaultModel().createProperty("urn:role");

  @Test
  void nommeLeGrapheDeLEtablissementEtRefuseUnCodeInvalide() {
    assertThat(MagasinFaits.nomGraphe("HPD-01")).isEqualTo("urn:sentinelle:etab:HPD-01:faits");
    assertThatThrownBy(() -> MagasinFaits.nomGraphe("a:b"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> MagasinFaits.nomGraphe(""))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> MagasinFaits.nomGraphe(null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void ajouteCopieEtIsoleLesEtablissements() {
    try (MagasinFaits magasin = MagasinFaits.enMemoire()) {
      magasin.ajouter("A", modele("urn:p1", "Awa", "medecin"));
      magasin.ajouter("A", modele("urn:p2", "Binta", "infirmier"));
      magasin.ajouter("B", modele("urn:p3", "Cheikh", "admin"));

      assertThat(magasin.taille("A")).isEqualTo(4);
      assertThat(magasin.taille("B")).isEqualTo(2);
      assertThat(magasin.taille("C")).isZero();

      Model copie = magasin.copier("A");
      copie.removeAll();
      assertThat(magasin.taille("A")).as("la copie est indépendante").isEqualTo(4);
    }
  }

  @Test
  void remplaceLEtatDesSujetsDUnReferentiel() {
    try (MagasinFaits magasin = MagasinFaits.enMemoire()) {
      magasin.ajouter("A", modele("urn:p1", "Awa", "medecin"));
      magasin.ajouter("A", modele("urn:p2", "Binta", "infirmier"));
      Model maj = modele("urn:p1", "Awa", "chef-de-service");
      maj.add(maj.createResource(), NOM, "anonyme");

      magasin.remplacerSujets("A", maj);

      Model faits = magasin.copier("A");
      Resource p1 = faits.getResource("urn:p1");
      assertThat(p1.listProperties(ROLE).toList()).hasSize(1);
      assertThat(p1.getProperty(ROLE).getString()).isEqualTo("chef-de-service");
      assertThat(faits.getResource("urn:p2").getProperty(ROLE).getString()).isEqualTo("infirmier");
    }
  }

  @Test
  void purgeUnSeulEtablissement() {
    try (MagasinFaits magasin = MagasinFaits.enMemoire()) {
      magasin.ajouter("A", modele("urn:p1", "Awa", "medecin"));
      magasin.ajouter("B", modele("urn:p3", "Cheikh", "admin"));

      magasin.purger("A");

      assertThat(magasin.taille("A")).isZero();
      assertThat(magasin.taille("B")).isEqualTo(2);
    }
  }

  @Test
  void lesFaitsPersistentSurDisque(@TempDir Path repertoire) {
    try (MagasinFaits magasin = MagasinFaits.ouvrir(repertoire)) {
      magasin.ajouter("A", modele("urn:p1", "Awa", "medecin"));
    }
    assertThat(repertoire.resolve("Data-0001")).isDirectory();
    try (MagasinFaits magasin = MagasinFaits.ouvrir(repertoire)) {
      assertThat(magasin.taille("A")).isEqualTo(2);
    }
  }

  private static Model modele(String sujet, String nom, String role) {
    Model m = ModelFactory.createDefaultModel();
    m.createResource(sujet).addProperty(NOM, nom).addProperty(ROLE, role);
    return m;
  }
}
