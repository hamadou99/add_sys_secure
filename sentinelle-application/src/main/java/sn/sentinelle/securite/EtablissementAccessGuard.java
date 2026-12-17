package sn.sentinelle.securite;

import java.util.function.Supplier;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;

/**
 * Cloisonnement par établissement (docs/07 §2) : une route qui contient {@code {etab}} n'est
 * accordée que si ce code figure dans l'attribut {@code etablissements} du jeton. Vérifié côté
 * serveur sur chaque requête, par la chaîne de sécurité ; un refus donne {@code 403}, que
 * l'établissement existe ou non.
 */
@Component
public class EtablissementAccessGuard implements AuthorizationManager<RequestAuthorizationContext> {

  public static final String VARIABLE = "etab";

  @Override
  @SuppressWarnings("deprecation")
  public AuthorizationDecision check(
      Supplier<Authentication> authentification, RequestAuthorizationContext contexte) {
    String etab = contexte.getVariables().get(VARIABLE);
    return new AuthorizationDecision(
        etab != null
            && authentification.get() instanceof JwtAuthenticationToken jeton
            && ConvertisseurJwt.utilisateur(jeton.getToken()).voit(etab));
  }
}
