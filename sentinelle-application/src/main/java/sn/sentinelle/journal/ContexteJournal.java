package sn.sentinelle.journal;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * Renseignements qu'un service ajoute à l'entrée du journal de la requête en cours :
 * l'établissement d'une alerte désignée par son seul identifiant ({@code /alertes/{id}}).
 */
public final class ContexteJournal {

  public static final String ATTRIBUT_ETABLISSEMENT =
      ContexteJournal.class.getName() + ".etablissement";

  private ContexteJournal() {}

  public static void etablissement(String code) {
    RequestAttributes attributs = RequestContextHolder.getRequestAttributes();
    if (attributs != null) {
      attributs.setAttribute(ATTRIBUT_ETABLISSEMENT, code, RequestAttributes.SCOPE_REQUEST);
    }
  }
}
