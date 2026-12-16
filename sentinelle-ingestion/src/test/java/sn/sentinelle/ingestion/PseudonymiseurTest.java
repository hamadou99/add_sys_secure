package sn.sentinelle.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** L2.3 et L2.8 : pseudonymisation, vecteurs partagés avec {@code tools/pseudonymiser.py}. */
class PseudonymiseurTest {

  static final Path VECTEURS = Path.of("..", "tools", "vecteurs_pseudonymisation.json");

  @Test
  @DisplayName("L2.8 les vecteurs partagés Java/Python donnent les mêmes pseudonymes")
  void vecteursPartages() throws IOException {
    JsonNode racine = new ObjectMapper().readTree(VECTEURS.toFile());
    assertThat(racine.path("vecteurs")).hasSizeGreaterThanOrEqualTo(5);
    for (JsonNode v : racine.path("vecteurs")) {
      Pseudonymiseur p = new Pseudonymiseur(HexFormat.of().parseHex(v.path("cle_hex").asText()));
      assertThat(p.pseudonymiser(v.path("identifiant").asText()))
          .as("pseudonyme de %s", v.path("identifiant"))
          .isEqualTo(v.path("pseudo").asText());
    }
    for (Map.Entry<String, JsonNode> c : racine.path("colonnes_nom_patient").properties()) {
      assertThat(Pseudonymiseur.estColonneNomPatient(c.getKey()))
          .as("colonne %s", c.getKey())
          .isEqualTo(c.getValue().asBoolean());
    }
  }

  @Test
  @DisplayName("EF-ING-07 pseudonyme HX- + 16 hexadécimaux, identité pour un pseudonyme existant")
  void formeDuPseudonyme() {
    Pseudonymiseur p = JeuPivot.pseudonymiseur();
    assertThat(p.pseudonymiser("PAT-1")).matches("HX-[0-9a-f]{16}");
    assertThat(p.pseudonymiser("PAT-1")).isEqualTo(p.pseudonymiser("\u00a0PAT-1 "));
    assertThat(p.pseudonymiser("HX-0001")).isEqualTo("HX-0001");
    assertThat(p.pseudonymiser("   ")).isEmpty();
    assertThat(Pseudonymiseur.estPseudonyme("HX-1")).isTrue();
    assertThat(Pseudonymiseur.estPseudonyme("hx-1")).isFalse();
    assertThat(Pseudonymiseur.estPseudonyme(null)).isFalse();
  }

  @Test
  void cleTropCourteRefusee() {
    assertThatThrownBy(() -> new Pseudonymiseur(new byte[16]))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Pseudonymiseur(null)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void laCleEstCopiee() {
    byte[] cle = JeuPivot.CLE.clone();
    Pseudonymiseur p = new Pseudonymiseur(cle);
    String avant = p.pseudonymiser("PAT-1");
    cle[0] ^= 1;
    assertThat(p.pseudonymiser("PAT-1")).isEqualTo(avant);
  }
}
