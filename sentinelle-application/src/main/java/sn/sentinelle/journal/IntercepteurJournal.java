package sn.sentinelle.journal;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import sn.sentinelle.web.UtilisateurCourant;

/**
 * Écrit dans le journal d'audit de l'outil les requêtes de l'API listées par {@link
 * RoutesJournalisees}, et tout refus, une fois la réponse connue (L5.5). Les refus prononcés par la
 * chaîne de sécurité, avant Spring MVC, sont écrits par {@code ReponsesSecurite}.
 */
@Component
public class IntercepteurJournal implements HandlerInterceptor {

  private static final Logger LOG = LoggerFactory.getLogger(IntercepteurJournal.class);

  private final JournalAuditService journal;

  public IntercepteurJournal(JournalAuditService journal) {
    this.journal = journal;
  }

  @Override
  public void afterCompletion(
      HttpServletRequest requete, HttpServletResponse reponse, Object handler, Exception ex) {
    int statut = reponse.getStatus();
    boolean refus = statut == 401 || statut == 403;
    Optional<RoutesJournalisees.Correspondance> route =
        refus
            ? Optional.of(RoutesJournalisees.pourRefus(requete))
            : RoutesJournalisees.trouver(requete);
    if (route.isEmpty()) {
      return;
    }
    ResultatJournal resultat =
        refus
            ? ResultatJournal.REFUS
            : ex == null && statut < 400 ? ResultatJournal.SUCCES : ResultatJournal.ERREUR;
    ecrire(journal, requete, route.get(), resultat);
  }

  public static void ecrire(
      JournalAuditService journal,
      HttpServletRequest requete,
      RoutesJournalisees.Correspondance route,
      ResultatJournal resultat) {
    Object etab = requete.getAttribute(ContexteJournal.ATTRIBUT_ETABLISSEMENT);
    if (etab == null) {
      etab = route.variables().get("etab");
    }
    if (etab == null) {
      etab = requete.getParameter("etab");
    }
    String ressource =
        requete.getQueryString() == null
            ? requete.getRequestURI()
            : requete.getRequestURI() + "?" + requete.getQueryString();
    try {
      journal.ecrire(
          UtilisateurCourant.nom(),
          etab == null ? null : etab.toString(),
          route.action(),
          ressource,
          requete.getRemoteAddr(),
          resultat);
    } catch (RuntimeException e) {
      LOG.error("Audit journal write failed for action {}", route.action(), e);
    }
  }
}
