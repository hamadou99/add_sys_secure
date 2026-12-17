package sn.sentinelle.journal;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Routes écrites dans le journal d'audit de l'outil et nom de leur action (docs/06, ENF-04) :
 * lectures d'alertes (liste, détail, « Mes alertes »), export, consultations, lecture du journal et
 * toute écriture. Un refus ({@code 401}, {@code 403}) est journalisé sur toutes les routes.
 */
public final class RoutesJournalisees {

  /** Action d'une écriture sans nom plus précis. */
  public static final String ECRITURE = "ECRITURE";

  /** Action d'un refus sur une route sans nom plus précis. */
  public static final String ACCES = "ACCES";

  private record Route(String methode, PathPattern motif, String action) {}

  /** Action reconnue et variables du chemin ({@code etab}, {@code alerteId}…). */
  public record Correspondance(String action, Map<String, String> variables) {}

  private static final PathPatternParser PARSEUR = new PathPatternParser();

  private static final List<Route> ROUTES =
      List.of(
          route("POST", "/api/v1/etablissements", "ETABLISSEMENT_CREE"),
          route("POST", "/api/v1/etablissements/{etab}/lots", "IMPORT_LOT"),
          route("POST", "/api/v1/etablissements/{etab}/executions", "EXECUTION_LANCEE"),
          route("PUT", "/api/v1/etablissements/{etab}/regles/{code}", "PARAMETRE_MODIFIE"),
          route("GET", "/api/v1/etablissements/{etab}/alertes", "LISTE_ALERTES"),
          route("GET", "/api/v1/etablissements/{etab}/alertes/export", "EXPORT"),
          route("GET", "/api/v1/etablissements/{etab}/consultations/{nom}", "CONSULTATION"),
          route("GET", "/api/v1/etablissements/{etab}/tableau-de-bord", "CONSULTATION"),
          route("GET", "/api/v1/etablissements/{etab}/rapport-conformite", "RAPPORT_CONFORMITE"),
          route("POST", "/api/v1/etablissements/{etab}/purges", "PURGE_DEMANDEE"),
          route("GET", "/api/v1/alertes/{alerteId}", "LECTURE_ALERTE"),
          route("POST", "/api/v1/alertes/{alerteId}/transitions", "TRANSITION_ALERTE"),
          route("GET", "/api/v1/moi/alertes", "LECTURE_MES_ALERTES"),
          route("POST", "/api/v1/moi/alertes/{alerteId}/justification", "JUSTIFICATION"),
          route("GET", "/api/v1/journal-audit", "LECTURE_JOURNAL"),
          route("GET", "/api/v1/journal-audit/verification", "VERIFICATION_JOURNAL"));

  /** Motif de secours, pour retrouver l'établissement d'une route non listée. */
  private static final PathPattern ETABLISSEMENT =
      PARSEUR.parse("/api/v1/etablissements/{etab}/**");

  private RoutesJournalisees() {}

  private static Route route(String methode, String motif, String action) {
    return new Route(methode, PARSEUR.parse(motif), action);
  }

  /**
   * Action journalisée de la requête ; pour une écriture non listée, {@link #ECRITURE} ; vide pour
   * une lecture non journalisée.
   */
  public static Optional<Correspondance> trouver(HttpServletRequest requete) {
    PathContainer chemin = chemin(requete);
    for (Route r : ROUTES) {
      if (r.methode().equals(requete.getMethod())) {
        PathPattern.PathMatchInfo info = r.motif().matchAndExtract(chemin);
        if (info != null) {
          return Optional.of(new Correspondance(r.action(), info.getUriVariables()));
        }
      }
    }
    if (!"GET".equals(requete.getMethod()) && !"HEAD".equals(requete.getMethod())) {
      return Optional.of(new Correspondance(ECRITURE, variables(chemin)));
    }
    return Optional.empty();
  }

  /** Comme {@link #trouver}, mais toujours une action ({@link #ACCES} à défaut) : pour un refus. */
  public static Correspondance pourRefus(HttpServletRequest requete) {
    return trouver(requete).orElseGet(() -> new Correspondance(ACCES, variables(chemin(requete))));
  }

  private static Map<String, String> variables(PathContainer chemin) {
    PathPattern.PathMatchInfo info = ETABLISSEMENT.matchAndExtract(chemin);
    return info == null ? Map.of() : info.getUriVariables();
  }

  private static PathContainer chemin(HttpServletRequest requete) {
    String uri = requete.getRequestURI();
    String contexte = requete.getContextPath();
    if (contexte != null && !contexte.isEmpty() && uri.startsWith(contexte)) {
      uri = uri.substring(contexte.length());
    }
    return PathContainer.parsePath(uri);
  }
}
