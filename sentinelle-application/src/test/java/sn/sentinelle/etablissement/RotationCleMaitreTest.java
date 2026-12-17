package sn.sentinelle.etablissement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.journal.JournalAuditService;

/** L8.3 : rotation de la clé maître sans changer les clés de pseudonymisation. */
class RotationCleMaitreTest extends IntegrationTest {

  @Autowired EtablissementRepository etablissements;
  @Autowired ChiffrementCles courante;
  @Autowired JournalAuditService journal;
  @Autowired TransactionTemplate transaction;
  @Autowired JdbcTemplate jdbc;

  private static byte[] maitre(int octet) {
    byte[] k = new byte[32];
    java.util.Arrays.fill(k, (byte) octet);
    return k;
  }

  @Test
  @DisplayName("Les clés chiffrées par l'ancienne clé maître sont rechiffrées, les autres laissées")
  void rotation() {
    ChiffrementCles ancienne = new ChiffrementCles(maitre(7));
    byte[] cle = ancienne.genererCle();
    etablissements.save(
        new Etablissement(
            "rot-a", "Rotation A", "Africa/Dakar", 24, ancienne.chiffrer(cle, "rot-a")));
    byte[] dejaAJour = courante.genererCle();
    etablissements.save(
        new Etablissement(
            "rot-b", "Rotation B", "Africa/Dakar", 24, courante.chiffrer(dejaAJour, "rot-b")));
    byte[] avantB = etablissements.findByCode("rot-b").orElseThrow().getClePseudoChiffree();

    RotationCleMaitre rotation = new RotationCleMaitre(etablissements, courante, journal, "");
    Integer n = transaction.execute(s -> rotation.executer(ancienne));

    assertThat(n).isEqualTo(1);
    byte[] apres = etablissements.findByCode("rot-a").orElseThrow().getClePseudoChiffree();
    assertThat(courante.dechiffrer(apres, "rot-a")).isEqualTo(cle);
    assertThat(etablissements.findByCode("rot-b").orElseThrow().getClePseudoChiffree())
        .isEqualTo(avantB);
    // Rejouée, la rotation ne trouve plus rien à faire.
    Integer encore = transaction.execute(s -> rotation.executer(ancienne));
    assertThat(encore).isZero();
  }

  @Test
  @DisplayName("Une clé indéchiffrable par les deux clés maîtres arrête tout, sans rien modifier")
  void cleInconnue() {
    ChiffrementCles ancienne = new ChiffrementCles(maitre(9));
    ChiffrementCles inconnue = new ChiffrementCles(maitre(11));
    byte[] cle = ancienne.genererCle();
    etablissements.save(
        new Etablissement(
            "rot-c", "Rotation C", "Africa/Dakar", 24, ancienne.chiffrer(cle, "rot-c")));
    etablissements.save(
        new Etablissement(
            "rot-d", "Rotation D", "Africa/Dakar", 24, inconnue.chiffrer(cle, "rot-d")));
    byte[] avantC = etablissements.findByCode("rot-c").orElseThrow().getClePseudoChiffree();
    RotationCleMaitre rotation = new RotationCleMaitre(etablissements, courante, journal, "");
    try {
      assertThatThrownBy(() -> transaction.execute(s -> rotation.executer(ancienne)))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("rot-d");
      assertThat(etablissements.findByCode("rot-c").orElseThrow().getClePseudoChiffree())
          .isEqualTo(avantC);
    } finally {
      jdbc.update("DELETE FROM etablissement WHERE code IN ('rot-c', 'rot-d')");
    }
  }
}
