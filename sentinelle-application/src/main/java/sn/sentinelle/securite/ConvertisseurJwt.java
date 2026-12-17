package sn.sentinelle.securite;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Jeton Keycloak → authentification Spring (L5.1) : nom = {@code preferred_username} (à défaut
 * {@code sub}) ; autorités = rôles de Sentinelle trouvés dans {@code realm_access.roles}, préfixés
 * par {@code ROLE_}. Les autres rôles du realm ({@code offline_access}…) sont ignorés.
 */
public final class ConvertisseurJwt implements Converter<Jwt, AbstractAuthenticationToken> {

  public static final String CLAIM_NOM = "preferred_username";
  public static final String CLAIM_ETABLISSEMENTS = "etablissements";
  public static final String CLAIM_PERSONNE = "personne_id";

  @Override
  public AbstractAuthenticationToken convert(Jwt jwt) {
    List<GrantedAuthority> autorites =
        roles(jwt).stream()
            .map(r -> (GrantedAuthority) new SimpleGrantedAuthority(r.autorite()))
            .toList();
    return new JwtAuthenticationToken(jwt, autorites, nom(jwt));
  }

  /** Utilisateur décrit par un jeton. */
  public static Utilisateur utilisateur(Jwt jwt) {
    return new Utilisateur(
        nom(jwt), roles(jwt), etablissements(jwt), texte(jwt.getClaims().get(CLAIM_PERSONNE)));
  }

  static String nom(Jwt jwt) {
    String nom = jwt.getClaimAsString(CLAIM_NOM);
    return nom == null || nom.isBlank() ? jwt.getSubject() : nom;
  }

  static Set<Role> roles(Jwt jwt) {
    Set<Role> roles = new LinkedHashSet<>();
    if (jwt.getClaims().get("realm_access") instanceof Map<?, ?> acces
        && acces.get("roles") instanceof Collection<?> noms) {
      noms.forEach(n -> Role.depuis(String.valueOf(n)).ifPresent(roles::add));
    }
    return roles;
  }

  /** Attribut {@code etablissements} : liste de codes, ou une seule chaîne. */
  static Set<String> etablissements(Jwt jwt) {
    Object valeur = jwt.getClaims().get(CLAIM_ETABLISSEMENTS);
    Set<String> codes = new LinkedHashSet<>();
    if (valeur instanceof Collection<?> liste) {
      liste.forEach(c -> ajouter(codes, c));
    } else {
      ajouter(codes, valeur);
    }
    return codes;
  }

  private static void ajouter(Set<String> codes, Object valeur) {
    String code = texte(valeur);
    if (code != null) {
      codes.add(code);
    }
  }

  private static String texte(Object valeur) {
    if (valeur instanceof Collection<?> liste) {
      return liste.isEmpty() ? null : texte(liste.iterator().next());
    }
    if (valeur == null || String.valueOf(valeur).isBlank()) {
      return null;
    }
    return String.valueOf(valeur).strip();
  }
}
