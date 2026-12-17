package sn.sentinelle.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.securite.Role;

/**
 * {@link Annuaire} lu dans Keycloak par l'API d'administration, avec le compte de service du client
 * confidentiel {@code sentinelle-annuaire} : rôles {@code view-users} et {@code view-realm} de
 * {@code realm-management}, en lecture seule ({@code view-realm} est exigé par Keycloak pour lister
 * les titulaires d'un rôle).
 */
public class AnnuaireKeycloak implements Annuaire {

  private static final Duration DELAI = Duration.ofSeconds(10);
  private static final int MAX = 500;

  private final SentinelleProperties.Annuaire config;
  private final ObjectMapper json;
  private final HttpClient http;
  private final Clock horloge;
  private String jeton;
  private Instant expiration = Instant.MIN;

  public AnnuaireKeycloak(SentinelleProperties.Annuaire config, ObjectMapper json) {
    this(config, json, Clock.systemUTC());
  }

  AnnuaireKeycloak(SentinelleProperties.Annuaire config, ObjectMapper json, Clock horloge) {
    this.config = config;
    this.json = json;
    this.horloge = horloge;
    this.http = HttpClient.newBuilder().connectTimeout(DELAI).build();
  }

  @Override
  public List<String> personne(String etablissement, String personneId) {
    return adresses(
        etablissement,
        admin(
            "/users?exact=true&briefRepresentation=false&max="
                + MAX
                + "&q="
                + encoder("personne_id:" + personneId)),
        u -> personneId.equals(premier(u.path("attributes").path("personne_id"))));
  }

  @Override
  public List<String> utilisateur(String etablissement, String nomUtilisateur) {
    return adresses(
        etablissement,
        admin("/users?exact=true&briefRepresentation=false&username=" + encoder(nomUtilisateur)),
        u -> nomUtilisateur.equalsIgnoreCase(u.path("username").asText()));
  }

  @Override
  public List<String> role(String etablissement, Role role) {
    return adresses(
        etablissement,
        admin(
            "/roles/"
                + encoder(role.name())
                + "/users?briefRepresentation=false&first=0&max="
                + MAX),
        u -> true);
  }

  private List<String> adresses(
      String etablissement, JsonNode utilisateurs, java.util.function.Predicate<JsonNode> garde) {
    Set<String> resultat = new LinkedHashSet<>();
    for (JsonNode u : utilisateurs) {
      String courriel = u.path("email").asText("");
      if (u.path("enabled").asBoolean(false)
          && !courriel.isBlank()
          && garde.test(u)
          && contient(u.path("attributes").path("etablissements"), etablissement)) {
        resultat.add(courriel.strip());
      }
    }
    return new ArrayList<>(resultat);
  }

  private static boolean contient(JsonNode valeurs, String valeur) {
    for (JsonNode v : valeurs) {
      if (valeur.equals(v.asText())) {
        return true;
      }
    }
    return false;
  }

  private static String premier(JsonNode valeurs) {
    return valeurs.isArray() && !valeurs.isEmpty() ? valeurs.get(0).asText() : null;
  }

  private JsonNode admin(String chemin) {
    HttpRequest requete =
        HttpRequest.newBuilder(
                URI.create(config.url() + "/admin/realms/" + encoder(config.realm()) + chemin))
            .timeout(DELAI)
            .header("Authorization", "Bearer " + jeton())
            .header("Accept", "application/json")
            .GET()
            .build();
    return envoyer(requete);
  }

  private synchronized String jeton() {
    Instant maintenant = horloge.instant();
    if (jeton != null && maintenant.isBefore(expiration)) {
      return jeton;
    }
    String corps =
        "grant_type=client_credentials&client_id="
            + encoder(config.clientId())
            + "&client_secret="
            + encoder(config.clientSecret());
    HttpRequest requete =
        HttpRequest.newBuilder(
                URI.create(
                    config.url()
                        + "/realms/"
                        + encoder(config.realm())
                        + "/protocol/openid-connect/token"))
            .timeout(DELAI)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(corps))
            .build();
    JsonNode reponse = envoyer(requete);
    jeton = reponse.path("access_token").asText();
    // Marge de 30 s sur la durée annoncée par Keycloak.
    expiration = maintenant.plusSeconds(Math.max(0, reponse.path("expires_in").asLong(60) - 30));
    return jeton;
  }

  private JsonNode envoyer(HttpRequest requete) {
    try {
      HttpResponse<byte[]> reponse = http.send(requete, HttpResponse.BodyHandlers.ofByteArray());
      if (reponse.statusCode() / 100 != 2) {
        throw new AnnuaireException(
            "Keycloak a répondu " + reponse.statusCode() + " à " + requete.uri().getPath());
      }
      return json.readTree(reponse.body());
    } catch (IOException e) {
      throw new AnnuaireException("Keycloak injoignable : " + e.getMessage(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AnnuaireException("Interrompu", e);
    }
  }

  private static String encoder(String valeur) {
    return URLEncoder.encode(valeur, StandardCharsets.UTF_8).replace("+", "%20");
  }

  /** Échec de lecture de l'annuaire. */
  public static class AnnuaireException extends RuntimeException {
    AnnuaireException(String message) {
      super(message);
    }

    AnnuaireException(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
