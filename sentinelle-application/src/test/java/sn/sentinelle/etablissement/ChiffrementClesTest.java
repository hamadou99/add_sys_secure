package sn.sentinelle.etablissement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** L3.3 : chiffrement AES-GCM des clés de pseudonymisation par la clé maître. */
class ChiffrementClesTest {

  private static final byte[] MAITRE = new byte[32];
  private final ChiffrementCles chiffrement = new ChiffrementCles(MAITRE);

  @Test
  @DisplayName("Une clé chiffrée se déchiffre pour le même établissement")
  void allerRetour() {
    byte[] cle = chiffrement.genererCle();

    byte[] chiffree = chiffrement.chiffrer(cle, "demo");

    assertThat(cle).hasSize(32);
    assertThat(chiffree).hasSize(1 + 12 + 32 + 16);
    assertThat(java.util.Arrays.equals(chiffree, 13, 45, cle, 0, 32)).isFalse();
    assertThat(chiffrement.dechiffrer(chiffree, "demo")).isEqualTo(cle);
  }

  @Test
  @DisplayName("Deux chiffrements de la même clé diffèrent (IV aléatoire)")
  void ivAleatoire() {
    byte[] cle = chiffrement.genererCle();
    assertThat(chiffrement.chiffrer(cle, "demo")).isNotEqualTo(chiffrement.chiffrer(cle, "demo"));
  }

  @Test
  @DisplayName("Une clé copiée vers un autre établissement ne se déchiffre pas")
  void lieeALEtablissement() {
    byte[] chiffree = chiffrement.chiffrer(chiffrement.genererCle(), "demo");
    assertThatThrownBy(() -> chiffrement.dechiffrer(chiffree, "autre"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  @DisplayName("Une clé altérée ou chiffrée par une autre clé maître est refusée")
  void alterationDetectee() {
    byte[] chiffree = chiffrement.chiffrer(chiffrement.genererCle(), "demo");
    byte[] alteree = chiffree.clone();
    alteree[alteree.length - 1] ^= 1;
    byte[] autreMaitre = new byte[32];
    autreMaitre[0] = 1;

    assertThatThrownBy(() -> chiffrement.dechiffrer(alteree, "demo"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new ChiffrementCles(autreMaitre).dechiffrer(chiffree, "demo"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> chiffrement.dechiffrer(new byte[] {2, 0, 0}, "demo"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  @DisplayName("La clé maître doit faire 32 octets en base64")
  void cleMaitreValidee() {
    assertThat(ChiffrementCles.decoderCleMaitre(Base64.getEncoder().encodeToString(MAITRE)))
        .hasSize(32);
    assertThatThrownBy(() -> ChiffrementCles.decoderCleMaitre(null))
        .hasMessageContaining("SENTINELLE_CLE_MAITRE");
    assertThatThrownBy(() -> ChiffrementCles.decoderCleMaitre("pas du base64 !"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(
            () ->
                ChiffrementCles.decoderCleMaitre(Base64.getEncoder().encodeToString(new byte[16])))
        .hasMessageContaining("32 octets");
  }
}
