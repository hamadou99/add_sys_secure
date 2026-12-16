package sn.sentinelle.semantique;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.RDFNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * L1.5 : consultations paramétrées. Nombres de lignes vérifiés avec rdflib sur le jeu « cours »
 * (patient {@code pat_02}, dossier {@code dos_02}).
 */
class MoteurConsultationTest {

  private static final Map<String, RDFNode> PARAMETRES =
      Map.of("patient", JeuCours.iri("pat_02"), "dossier", JeuCours.iri("dos_02"));

  private static Model modele;
  private final MoteurConsultation moteur = new MoteurConsultation();

  @BeforeAll
  static void preparer() {
    modele = JeuCours.prepare();
  }

  @Test
  void chaqueConsultationRenvoieLeNombreDeLignesAttendu() {
    Map<String, Integer> attendu = Map.of("C01", 2, "C02", 3, "C03", 3, "C04", 9, "C05", 3);
    for (DefinitionConsultation c : JeuCours.actifs().consultations().values()) {
      assertThat(moteur.executer(c, modele, PARAMETRES).lignes())
          .as("lignes de %s", c.code())
          .hasSize(attendu.get(c.code()));
    }
  }

  @Test
  void lesColonnesSuiventLaProjection() {
    Tableau c01 = moteur.executer(JeuCours.actifs().consultation("C01"), modele, PARAMETRES);
    assertThat(c01.colonnes()).containsExactly("professionnel", "nom", "role", "depuis");
    assertThat(c01.lignes()).allSatisfy(l -> assertThat(l).hasSize(4));
    assertThatThrownBy(() -> c01.lignes().add(null))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void refuseUneConsultationSansSonParametre() {
    DefinitionConsultation c05 = JeuCours.actifs().consultation("C05");
    assertThatThrownBy(() -> moteur.executer(c05, modele, Map.of()))
        .isInstanceOf(SemantiqueException.class)
        .hasMessageContaining("?dossier");
  }
}
