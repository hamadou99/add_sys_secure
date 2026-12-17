package sn.sentinelle.semantique;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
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

  @Test
  void purgeLesEvenementsAnterieursALaLimiteSansToucherAuxReferentiels() {
    String hao = "https://example.org/healthaccessonto#";
    String prov = "http://www.w3.org/ns/prov#";
    String ttl =
        """
        @prefix hao: <%s> .
        @prefix prov: <%s> .
        @prefix xsd: <http://www.w3.org/2001/XMLSchema#> .
        <urn:acces:ancien> a hao:DemandeAcces ; prov:startedAtTime "2024-01-10T08:00:00Z"^^xsd:dateTime ;
          hao:demandeur <urn:personne:p1> .
        <urn:acces:recent> a hao:DemandeAcces ; prov:startedAtTime "2026-11-10T08:00:00Z"^^xsd:dateTime ;
          hao:demandeur <urn:personne:p1> .
        <urn:session:close> a hao:SessionPrivilegiee ; prov:startedAtTime "2024-01-01T08:00:00Z"^^xsd:dateTime ;
          prov:endedAtTime "2024-01-01T09:00:00Z"^^xsd:dateTime .
        <urn:session:ouverte> a hao:SessionPrivilegiee ; prov:startedAtTime "2024-01-01T08:00:00Z"^^xsd:dateTime .
        <urn:relation:finie> a hao:RelationDeSoin ; prov:startedAtTime "2023-01-01T00:00:00Z"^^xsd:dateTime ;
          prov:endedAtTime "2024-06-30T00:00:00+00:00"^^xsd:dateTime .
        <urn:relation:active> a hao:RelationDeSoin ; prov:startedAtTime "2023-01-01T00:00:00Z"^^xsd:dateTime .
        <urn:personne:p1> a hao:Personne .
        <urn:alerte:x> <urn:concerne> <urn:acces:ancien> .
        """
            .formatted(hao, prov);
    Model lot = ModelFactory.createDefaultModel();
    lot.read(new java.io.StringReader(ttl), null, "TTL");
    try (MagasinFaits magasin = MagasinFaits.enMemoire()) {
      magasin.ajouter("A", lot);
      magasin.ajouter("B", lot);
      long avant = magasin.taille("A");

      MagasinFaits.BilanPurge bilan =
          magasin.purgerAvant("A", java.time.Instant.parse("2024-12-01T00:00:00Z"));

      assertThat(bilan.acces()).isEqualTo(1);
      assertThat(bilan.sessions()).isEqualTo(1);
      assertThat(bilan.relationsDeSoin()).isEqualTo(1);
      assertThat(bilan.triplets()).isEqualTo(avant - magasin.taille("A")).isEqualTo(10);
      Model faits = magasin.copier("A");
      assertThat(faits.containsResource(faits.getResource("urn:acces:ancien"))).isFalse();
      assertThat(faits.containsResource(faits.getResource("urn:session:close"))).isFalse();
      assertThat(faits.containsResource(faits.getResource("urn:relation:finie"))).isFalse();
      for (String garde :
          List.of(
              "urn:acces:recent",
              "urn:session:ouverte",
              "urn:relation:active",
              "urn:personne:p1")) {
        assertThat(faits.containsResource(faits.getResource(garde))).as(garde).isTrue();
      }
      assertThat(magasin.taille("B")).as("autre établissement intact").isEqualTo(avant);
    }
  }

  @Test
  void exporteEtReimporteTousLesGraphesSurDisque(@TempDir Path dossier) {
    java.io.ByteArrayOutputStream sauvegarde = new java.io.ByteArrayOutputStream();
    try (MagasinFaits source = MagasinFaits.ouvrir(dossier.resolve("source"))) {
      source.ajouter("A", modele("urn:p1", "Awa Ndiaye", "medecin"));
      source.ajouter("B", modele("urn:p3", "Cheikh", "admin"));
      assertThat(source.exporter(sauvegarde)).isEqualTo(4);
    }
    try (MagasinFaits cible = MagasinFaits.ouvrir(dossier.resolve("cible"))) {
      assertThat(cible.importer(new java.io.ByteArrayInputStream(sauvegarde.toByteArray())))
          .isEqualTo(4);
      assertThat(cible.tailleTotale()).isEqualTo(4);
      assertThat(cible.copier("A").isIsomorphicWith(modele("urn:p1", "Awa Ndiaye", "medecin")))
          .isTrue();
      assertThat(cible.taille("B")).isEqualTo(2);
    }
  }

  @Test
  void nAjouteRienSiLaSauvegardeEstIllisible() {
    try (MagasinFaits magasin = MagasinFaits.enMemoire()) {
      byte[] tronquee = "<urn:s> <urn:p> \"o\" <urn:g> .\n<urn:s> <urn:p".getBytes();
      assertThatThrownBy(() -> magasin.importer(new java.io.ByteArrayInputStream(tronquee)))
          .isInstanceOf(RuntimeException.class);
      assertThat(magasin.tailleTotale()).isZero();
    }
  }
}
