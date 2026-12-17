package sn.sentinelle.ingestion.keycloak;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lit les utilisateurs d'un realm par l'API d'administration de Keycloak et les met au format
 * d'export ({@code users} avec {@code realmRoles} effectifs et chemins de {@code groups}, {@code
 * groups} avec leurs attributs) pour {@link AdaptateurKeycloak}.
 *
 * <p>Authentification : client confidentiel à compte de service (rôles {@code view-users} et {@code
 * query-groups} de {@code realm-management}), flux {@code client_credentials}. Lecture seule.
 */
public final class LecteurKeycloak {

  private static final Duration DELAI = Duration.ofSeconds(30);
  private static final int PAGE = 100;

  private final String racine;
  private final String realm;
  private final String clientId;
  private final String secret;
  private final ObjectMapper json = new ObjectMapper();
  private final HttpClient http = HttpClient.newBuilder().connectTimeout(DELAI).build();
  private String jeton;

  /**
   * @param racine URL de Keycloak, contexte compris (ex. {@code https://iam.hopital.sn/auth})
   */
  public LecteurKeycloak(String racine, String realm, String clientId, String secret) {
    this.racine = racine.replaceAll("/+$", "");
    this.realm = realm;
    this.clientId = clientId;
    this.secret = secret;
  }

  /** Realm au format d'export (utilisateurs, groupes rencontrés ; rôles déjà effectifs). */
  public ObjectNode lire() {
    jeton = jeton();
    ObjectNode resultat = json.createObjectNode();
    ArrayNode utilisateurs = resultat.putArray("users");
    Map<String, JsonNode> groupes = new LinkedHashMap<>();
    for (int premier = 0; ; premier += PAGE) {
      JsonNode page = get("/users?briefRepresentation=false&first=" + premier + "&max=" + PAGE);
      for (JsonNode u : page) {
        String id = u.path("id").asText();
        ObjectNode copie = ((ObjectNode) u).deepCopy();
        ArrayNode roles = copie.putArray("realmRoles");
        get("/users/" + id + "/role-mappings/realm/composite")
            .forEach(r -> roles.add(r.path("name").asText()));
        ArrayNode chemins = copie.putArray("groups");
        for (JsonNode g : get("/users/" + id + "/groups?briefRepresentation=false")) {
          chemins.add(g.path("path").asText());
          groupes.putIfAbsent(g.path("path").asText(), g);
        }
        utilisateurs.add(copie);
      }
      if (page.size() < PAGE) {
        break;
      }
    }
    ArrayNode g = resultat.putArray("groups");
    groupes.values().forEach(g::add);
    return resultat;
  }

  private JsonNode get(String chemin) {
    return envoyer(
        HttpRequest.newBuilder(URI.create(racine + "/admin/realms/" + encoder(realm) + chemin))
            .timeout(DELAI)
            .header("Authorization", "Bearer " + jeton)
            .header("Accept", "application/json")
            .GET()
            .build());
  }

  private String jeton() {
    String corps =
        "grant_type=client_credentials&client_id="
            + encoder(clientId)
            + "&client_secret="
            + encoder(secret);
    return envoyer(
            HttpRequest.newBuilder(
                    URI.create(
                        racine + "/realms/" + encoder(realm) + "/protocol/openid-connect/token"))
                .timeout(DELAI)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(corps))
                .build())
        .path("access_token")
        .asText();
  }

  private JsonNode envoyer(HttpRequest requete) {
    try {
      HttpResponse<byte[]> r = http.send(requete, HttpResponse.BodyHandlers.ofByteArray());
      if (r.statusCode() / 100 != 2) {
        throw new IllegalStateException(
            "Keycloak a répondu " + r.statusCode() + " à " + requete.uri().getPath());
      }
      return json.readTree(r.body());
    } catch (IOException e) {
      throw new IllegalStateException("Keycloak injoignable : " + e.getMessage(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrompu", e);
    }
  }

  private static String encoder(String v) {
    return URLEncoder.encode(v, StandardCharsets.UTF_8).replace("+", "%20");
  }
}
