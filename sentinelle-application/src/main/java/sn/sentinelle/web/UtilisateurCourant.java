package sn.sentinelle.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Nom de l'utilisateur de la requête en cours, pour les colonnes {@code depose_par} et {@code
 * declenchee_par}. Sans authentification (avant le lot 5, L5.1), le nom est {@value #ANONYME}.
 */
public final class UtilisateurCourant {

  public static final String ANONYME = "anonyme";

  private UtilisateurCourant() {}

  public static String nom() {
    if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributs) {
      HttpServletRequest requete = attributs.getRequest();
      if (requete.getUserPrincipal() != null) {
        return requete.getUserPrincipal().getName();
      }
    }
    return ANONYME;
  }
}
