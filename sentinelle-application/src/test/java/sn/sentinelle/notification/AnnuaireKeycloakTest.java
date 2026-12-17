package sn.sentinelle.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.securite.KeycloakDeTest;
import sn.sentinelle.securite.Role;

/**
 * L7.1 : adresses des destinataires lues dans un vrai Keycloak (realm {@code
 * deploy/keycloak/realm-sentinelle.json}), par le compte de service {@code sentinelle-annuaire}
 * dont le secret est substitué à l'import ({@code SENTINELLE_ANNUAIRE_SECRET}).
 */
class AnnuaireKeycloakTest {

  private static AnnuaireKeycloak annuaire(String secret) {
    return new AnnuaireKeycloak(
        new SentinelleProperties.Annuaire(
            KeycloakDeTest.racine(), "sentinelle", "sentinelle-annuaire", secret),
        new ObjectMapper());
  }

  @Test
  @DisplayName("Personne, utilisateur, rôle : adresses des comptes actifs de l'établissement")
  void adresses() {
    AnnuaireKeycloak a = annuaire(KeycloakDeTest.SECRET_ANNUAIRE);

    assertThat(a.personne("demo", "P-INF-01"))
        .containsExactly("professionnel.demo@sentinelle.example");
    assertThat(a.personne("autre", "P-INF-01")).as("autre établissement").isEmpty();
    assertThat(a.personne("demo", "P-INF")).as("attribut exact").isEmpty();
    assertThat(a.utilisateur("demo", "dpo.demo")).containsExactly("dpo.demo@sentinelle.example");
    assertThat(a.utilisateur("demo", "admin.plateforme"))
        .as("sans l'établissement dans ses attributs")
        .isEmpty();
    assertThat(a.role("demo", Role.DPO)).containsExactly("dpo.demo@sentinelle.example");
    assertThat(a.role("demo", Role.RSSI)).containsExactly("rssi.demo@sentinelle.example");
    assertThat(a.role("autre", Role.RSSI)).isEmpty();
  }

  @Test
  @DisplayName("Mauvais secret : échec explicite, pas de liste vide trompeuse")
  void mauvaisSecret() {
    assertThatThrownBy(() -> annuaire("faux").role("demo", Role.DPO))
        .isInstanceOf(AnnuaireKeycloak.AnnuaireException.class)
        .hasMessageContaining("401");
  }
}
