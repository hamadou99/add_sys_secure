package sn.sentinelle.semantique;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.shacl.vocabulary.SHACL;
import org.junit.jupiter.api.Test;

/** L1.6 : validation SHACL de qualité, comme l'oracle (conforme, puis lot abîmé détecté). */
class ValidateurQualiteTest {

  private final ValidateurQualite validateur = new ValidateurQualite(JeuCours.actifs());

  @Test
  void leJeuDuCoursEstConforme() {
    assertThat(validateur.valider(JeuCours.prepare())).isEmpty();
  }

  @Test
  void unAccesSansDemandeurEstUneViolation() {
    Model abime = JeuCours.prepare();
    Resource da01 = abime.getResource(JeuCours.PREFIXE + "da_01");
    da01.removeAll(ResourceFactory.createProperty(JeuCours.HAO, "demandeur"));

    List<ViolationQualite> violations = validateur.valider(abime);

    assertThat(violations).hasSize(1);
    ViolationQualite v = violations.get(0);
    assertThat(v.noeud()).isEqualTo(da01.getURI());
    assertThat(v.chemin()).contains("demandeur");
    assertThat(v.message()).isEqualTo("Accès sans demandeur unique identifié.");
    assertThat(v.severite()).isEqualTo(ViolationQualite.Severite.VIOLATION);
  }

  @Test
  void deuxComptesPourUnAccesSontUnAvertissement() {
    Model modele = JeuCours.prepare();
    Resource da01 = modele.getResource(JeuCours.PREFIXE + "da_01");
    var compteUtilise = ResourceFactory.createProperty(JeuCours.HAO, "compteUtilise");
    da01.addProperty(compteUtilise, modele.createResource("urn:compte:1"));
    da01.addProperty(compteUtilise, modele.createResource("urn:compte:2"));

    assertThat(validateur.valider(modele))
        .extracting(ViolationQualite::severite)
        .containsExactly(ViolationQualite.Severite.AVERTISSEMENT);
  }

  @Test
  void lesNoeudsAnonymesEtLesContraintesDeNoeudSontRapportes() {
    Model formes =
        ModelFactory.createDefaultModel()
            .read(
                new java.io.StringReader(
                    """
                    @prefix sh: <http://www.w3.org/ns/shacl#> .
                    <urn:forme> a sh:NodeShape ; sh:targetClass <urn:C> ;
                      sh:severity sh:Info ; sh:datatype <urn:aucun> ; sh:message "info" .
                    """),
                null,
                "TTL");
    Model donnees = ModelFactory.createDefaultModel();
    donnees
        .createResource()
        .addProperty(org.apache.jena.vocabulary.RDF.type, donnees.createResource("urn:C"));

    List<ViolationQualite> violations = new ValidateurQualite(formes).valider(donnees);

    assertThat(violations).hasSize(1);
    assertThat(violations.get(0).chemin()).isNull();
    assertThat(violations.get(0).noeud()).isNotBlank();
    assertThat(violations.get(0).severite()).isEqualTo(ViolationQualite.Severite.INFO);
    assertThat(ValidateurQualite.severite(SHACL.Violation))
        .isEqualTo(ViolationQualite.Severite.VIOLATION);
  }
}
