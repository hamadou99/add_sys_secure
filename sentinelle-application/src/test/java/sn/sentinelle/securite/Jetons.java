package sn.sentinelle.securite;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Jetons Keycloak simulés pour les tests (mêmes revendications que le realm d'exemple). */
public final class Jetons {

  private Jetons() {}

  public static Jwt jwt(
      String nom, Collection<Role> roles, Collection<String> etablissements, String personneId) {
    Jwt.Builder b =
        Jwt.withTokenValue("jeton-de-test")
            .header("alg", "none")
            .subject("sub-" + nom)
            .issuer("http://localhost:8180/auth/realms/sentinelle")
            .audience(List.of("sentinelle-api"))
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(300))
            .claim(ConvertisseurJwt.CLAIM_NOM, nom)
            .claim("realm_access", Map.of("roles", roles.stream().map(Role::name).toList()))
            .claim(ConvertisseurJwt.CLAIM_ETABLISSEMENTS, List.copyOf(etablissements));
    if (personneId != null && !personneId.isBlank()) {
      b.claim(ConvertisseurJwt.CLAIM_PERSONNE, personneId);
    }
    return b.build();
  }

  public static AbstractAuthenticationToken authentification(
      String nom, Collection<Role> roles, Collection<String> etablissements, String personneId) {
    return new ConvertisseurJwt().convert(jwt(nom, roles, etablissements, personneId));
  }

  /** Requête authentifiée par ce jeton. */
  public static RequestPostProcessor jeton(
      String nom, Collection<Role> roles, Collection<String> etablissements, String personneId) {
    return authentication(authentification(nom, roles, etablissements, personneId));
  }

  /** Requête d'un utilisateur ayant un seul rôle sur un établissement. */
  public static RequestPostProcessor jeton(Role role, String etablissement) {
    return jeton(role.name().toLowerCase(), List.of(role), List.of(etablissement), null);
  }

  public static RequestPostProcessor de(WithMockJwt a) {
    return jeton(
        a.nom(), Arrays.asList(a.roles()), Arrays.asList(a.etablissements()), a.personneId());
  }
}
