package sn.sentinelle.securite;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import sn.sentinelle.journal.IntercepteurJournal;
import sn.sentinelle.journal.JournalAuditService;
import sn.sentinelle.journal.ResultatJournal;
import sn.sentinelle.journal.RoutesJournalisees;

/**
 * Réponses de la chaîne de sécurité en {@code application/problem+json} : {@code 401} sans jeton
 * valide (avec l'en-tête {@code WWW-Authenticate}), {@code 403} pour un rôle ou un établissement
 * non autorisé. Un {@code 403} est écrit dans le journal d'audit de l'outil (docs/07 §4) ; un
 * {@code 401} ne l'est pas : la requête n'a pas d'auteur identifiable.
 */
@Component
public class ReponsesSecurite implements AuthenticationEntryPoint, AccessDeniedHandler {

  private static final String TYPE = "https://sentinelle.example/problemes/";

  private final BearerTokenAuthenticationEntryPoint bearer =
      new BearerTokenAuthenticationEntryPoint();
  private final ObjectMapper json;
  private final JournalAuditService journal;

  public ReponsesSecurite(ObjectMapper json, JournalAuditService journal) {
    this.json = json;
    this.journal = journal;
  }

  @Override
  public void commence(
      HttpServletRequest requete, HttpServletResponse reponse, AuthenticationException e)
      throws IOException {
    bearer.commence(requete, reponse, e);
    ecrire(
        reponse,
        HttpStatus.UNAUTHORIZED,
        "non-authentifie",
        "Authentification requise",
        "Un jeton d'accès valide est requis.");
  }

  @Override
  public void handle(
      HttpServletRequest requete, HttpServletResponse reponse, AccessDeniedException e)
      throws IOException {
    IntercepteurJournal.ecrire(
        journal, requete, RoutesJournalisees.pourRefus(requete), ResultatJournal.REFUS);
    ecrire(
        reponse,
        HttpStatus.FORBIDDEN,
        "interdit",
        "Accès refusé",
        "Votre rôle ou votre établissement ne permet pas cette action.");
  }

  private void ecrire(
      HttpServletResponse reponse, HttpStatus statut, String type, String titre, String detail)
      throws IOException {
    ProblemDetail probleme = ProblemDetail.forStatusAndDetail(statut, detail);
    probleme.setType(URI.create(TYPE + type));
    probleme.setTitle(titre);
    reponse.setStatus(statut.value());
    reponse.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    reponse.setCharacterEncoding("UTF-8");
    json.writeValue(reponse.getOutputStream(), probleme);
  }
}
