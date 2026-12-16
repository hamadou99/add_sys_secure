package sn.sentinelle.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.apache.jena.irix.IRIs;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * {@code docs/04} §3 : IRI déterministes, accents et espaces (mêmes sorties que le script Python).
 */
class IriPivotTest {

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "A-0001|A-0001",
        "Unité de crise|Unité%20de%20crise",
        "a/b#c?d|a%2Fb%23c%3Fd",
        "100%|100%25",
        "service_1.2~x|service_1.2~x",
        "Ndèye|Ndèye"
      })
  @DisplayName("Encodage RFC 3987 identique à encoder() de tools/pivot_vers_rdf.py")
  void encodage(String identifiant, String attendu) {
    assertThat(IriPivot.encoder(identifiant)).isEqualTo(attendu);
    assertThat(IriPivot.decoder(attendu)).isEqualTo(identifiant);
  }

  @Test
  void formesUnicodeNormaliseesEnNfc() {
    assertThat(IriPivot.encoder("Nde\u0300ye")).isEqualTo("Ndèye");
  }

  @Test
  void horsUcscharEncodes() {
    assertThat(IriPivot.encoder("\u0085x\uE000")).isEqualTo("%C2%85x%EE%80%80");
    assertThat(IriPivot.encoder("😀")).isEqualTo("😀");
    assertThat(IriPivot.decoder("😀%20")).isEqualTo("😀 ");
  }

  @Test
  void irisValides() {
    IriPivot iri = IriPivot.pour("https://sentinelle.example/id", "demo");
    assertThat(iri.base()).isEqualTo("https://sentinelle.example/id/demo/");
    String personne = iri.iri("personne", "Aïda Ndiaye #2");
    assertThat(personne)
        .isEqualTo("https://sentinelle.example/id/demo/personne/Aïda%20Ndiaye%20%232");
    assertThat(IRIs.check(personne)).isTrue();
    assertThat(iri.prefixe("acces")).isEqualTo("https://sentinelle.example/id/demo/acces/");
  }

  @Test
  void baseSansBarreRefusee() {
    assertThatThrownBy(() -> new IriPivot("https://x"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new IriPivot(null)).isInstanceOf(IllegalArgumentException.class);
  }
}
