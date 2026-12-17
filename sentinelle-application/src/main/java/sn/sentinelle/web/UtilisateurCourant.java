package sn.sentinelle.web;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import sn.sentinelle.securite.ConvertisseurJwt;
import sn.sentinelle.securite.Utilisateur;

/**
 * Utilisateur de la requête en cours, lu dans le jeton OIDC (L5.1). Hors requête (planificateur,
 * traitements asynchrones), il n'y a pas d'utilisateur : {@link #nom()} vaut alors {@value #AUCUN}.
 */
public final class UtilisateurCourant {

  /** Nom écrit quand aucune authentification n'est disponible (hors requête). */
  public static final String AUCUN = "anonyme";

  private UtilisateurCourant() {}

  public static Optional<Utilisateur> courant() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth instanceof JwtAuthenticationToken jeton && jeton.isAuthenticated()) {
      return Optional.of(ConvertisseurJwt.utilisateur(jeton.getToken()));
    }
    return Optional.empty();
  }

  /**
   * @throws IllegalStateException hors d'une requête authentifiée (la configuration de sécurité
   *     l'interdit sur toutes les routes de l'API)
   */
  public static Utilisateur exiger() {
    return courant().orElseThrow(() -> new IllegalStateException("No authenticated user"));
  }

  public static String nom() {
    return courant().map(Utilisateur::nom).orElse(AUCUN);
  }
}
