package sn.sentinelle.web;

import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Erreurs de l'API en {@code application/problem+json} (RFC 9457, L3.2). Les codes suivent {@code
 * docs/06} : {@code 404} introuvable, {@code 409} conflit, {@code 422} validation.
 */
@RestControllerAdvice
public class GestionnaireErreurs extends ResponseEntityExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(GestionnaireErreurs.class);
  private static final String TYPE = "https://sentinelle.example/problemes/";

  @ExceptionHandler(IntrouvableException.class)
  ProblemDetail introuvable(IntrouvableException e) {
    return probleme(HttpStatus.NOT_FOUND, "introuvable", "Ressource introuvable", e.getMessage());
  }

  @ExceptionHandler(ConflitException.class)
  ProblemDetail conflit(ConflitException e) {
    return probleme(HttpStatus.CONFLICT, "conflit", "Conflit", e.getMessage());
  }

  @ExceptionHandler(InvalideException.class)
  ProblemDetail invalide(InvalideException e) {
    return probleme(
        HttpStatus.UNPROCESSABLE_ENTITY, "invalide", "Données invalides", e.getMessage());
  }

  @ExceptionHandler({ConstraintViolationException.class, MethodArgumentTypeMismatchException.class})
  ProblemDetail parametreInvalide(Exception e) {
    return probleme(
        HttpStatus.UNPROCESSABLE_ENTITY, "invalide", "Données invalides", e.getMessage());
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException e,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest requete) {
    StringBuilder detail = new StringBuilder();
    e.getBindingResult()
        .getFieldErrors()
        .forEach(
            f ->
                detail
                    .append(detail.isEmpty() ? "" : " ; ")
                    .append(f.getField())
                    .append(" : ")
                    .append(f.getDefaultMessage()));
    return ResponseEntity.unprocessableEntity()
        .body(
            probleme(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "invalide",
                "Données invalides",
                detail.toString()));
  }

  @Override
  protected ResponseEntity<Object> handleHandlerMethodValidationException(
      HandlerMethodValidationException e,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest requete) {
    StringBuilder detail = new StringBuilder();
    e.getAllErrors()
        .forEach(
            erreur ->
                detail.append(detail.isEmpty() ? "" : " ; ").append(erreur.getDefaultMessage()));
    return ResponseEntity.unprocessableEntity()
        .body(
            probleme(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "invalide",
                "Données invalides",
                detail.toString()));
  }

  @ExceptionHandler(Exception.class)
  ProblemDetail inattendue(Exception e) {
    LOG.error("Unexpected error", e);
    return probleme(
        HttpStatus.INTERNAL_SERVER_ERROR,
        "erreur-interne",
        "Erreur interne",
        "Une erreur inattendue est survenue.");
  }

  static ProblemDetail probleme(HttpStatus statut, String type, String titre, String detail) {
    ProblemDetail probleme = ProblemDetail.forStatusAndDetail(statut, detail);
    probleme.setType(URI.create(TYPE + type));
    probleme.setTitle(titre);
    return probleme;
  }
}
