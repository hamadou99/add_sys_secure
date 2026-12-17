package sn.sentinelle.securite;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** L5.1 : conversion d'un jeton Keycloak en utilisateur de Sentinelle. */
class ConvertisseurJwtTest {

  private static Jwt.Builder base() {
    return Jwt.withTokenValue("t")
        .header("alg", "none")
        .subject("sub-1")
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(60));
  }

  @Test
  @DisplayName("Rôles de realm_access.roles préfixés ROLE_, rôles inconnus ignorés")
  void roles() {
    Jwt jwt =
        base()
            .claim("preferred_username", "dpo.demo")
            .claim("realm_access", Map.of("roles", List.of("DPO", "offline_access", "uma")))
            .claim("etablissements", List.of("demo", "hopital-b"))
            .build();
    var auth = new ConvertisseurJwt().convert(jwt);
    assertThat(auth.getName()).isEqualTo("dpo.demo");
    assertThat(auth.getAuthorities())
        .extracting(GrantedAuthority::getAuthority)
        .containsExactly("ROLE_DPO");
    Utilisateur u = ConvertisseurJwt.utilisateur(jwt);
    assertThat(u.roles()).containsExactly(Role.DPO);
    assertThat(u.etablissements()).containsExactlyInAnyOrder("demo", "hopital-b");
    assertThat(u.voit("demo")).isTrue();
    assertThat(u.voit("autre")).isFalse();
    assertThat(u.personneId()).isNull();
  }

  @Test
  @DisplayName("Sans preferred_username : sub ; établissement en chaîne ; personne_id en liste")
  void variantes() {
    Jwt jwt =
        base().claim("etablissements", "demo").claim("personne_id", List.of("P-INF-01")).build();
    Utilisateur u = ConvertisseurJwt.utilisateur(jwt);
    assertThat(u.nom()).isEqualTo("sub-1");
    assertThat(u.roles()).isEmpty();
    assertThat(u.etablissements()).isEqualTo(Set.of("demo"));
    assertThat(u.personneId()).isEqualTo("P-INF-01");
    assertThat(new ConvertisseurJwt().convert(jwt).getAuthorities()).isEmpty();
  }
}
