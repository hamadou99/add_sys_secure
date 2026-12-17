package sn.sentinelle.securite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import sn.sentinelle.IntegrationTest;

/**
 * L5.1 de bout en bout : le realm d'exemple {@code deploy/keycloak/realm-sentinelle.json} est
 * importé dans un vrai Keycloak 26 ; ses jetons sont acceptés par l'application (émetteur, clés,
 * audience) et portent les rôles, les établissements et la personne attendus.
 *
 * <p>Pour obtenir des jetons sans navigateur, le test ouvre le flux « mot de passe » du client
 * {@code sentinelle-web} et retire l'obligation de changer le mot de passe et de configurer le TOTP
 * des utilisateurs de démonstration : rien d'autre n'est changé dans le realm.
 */
class KeycloakRealmTest extends IntegrationTest {

  private static final Path REALM = Path.of("..", "deploy", "keycloak", "realm-sentinelle.json");
  private static final String MOT_DE_PASSE = "demo-a-changer";

  static final GenericContainer<?> KEYCLOAK =
      new GenericContainer<>("keycloak/keycloak:26.0")
          .withCommand("start-dev", "--import-realm", "--http-relative-path=/auth")
          .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", "admin")
          .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", "admin-de-test")
          .withCopyToContainer(
              Transferable.of(realmPourTest()), "/opt/keycloak/data/import/realm-sentinelle.json")
          .withExposedPorts(8080)
          .waitingFor(
              Wait.forHttp("/auth/realms/sentinelle")
                  .forStatusCode(200)
                  .withStartupTimeout(Duration.ofMinutes(4)));

  static {
    KEYCLOAK.start();
  }

  @DynamicPropertySource
  static void oidc(DynamicPropertyRegistry registre) {
    registre.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> realm());
    registre.add(
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
        () -> realm() + "/protocol/openid-connect/certs");
  }

  private static String racine() {
    return "http://" + KEYCLOAK.getHost() + ":" + KEYCLOAK.getMappedPort(8080) + "/auth";
  }

  private static String realm() {
    return racine() + "/realms/sentinelle";
  }

  private static byte[] realmPourTest() {
    try {
      ObjectMapper json = new ObjectMapper();
      ObjectNode realm = (ObjectNode) json.readTree(Files.readAllBytes(REALM));
      for (JsonNode client : realm.get("clients")) {
        if (client.get("clientId").asText().equals("sentinelle-web")) {
          ((ObjectNode) client).put("directAccessGrantsEnabled", true);
        }
      }
      for (JsonNode utilisateur : realm.get("users")) {
        ((ObjectNode) utilisateur).remove("requiredActions");
        for (JsonNode cred : (ArrayNode) utilisateur.get("credentials")) {
          ((ObjectNode) cred).put("temporary", false);
        }
      }
      return json.writeValueAsBytes(realm);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static JsonNode poster(String url, Map<String, String> formulaire) throws Exception {
    String corps =
        formulaire.entrySet().stream()
            .map(
                e ->
                    URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
                        + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
    HttpResponse<String> r =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(URI.create(url))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(corps))
                    .build(),
                HttpResponse.BodyHandlers.ofString());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
    return new ObjectMapper().readTree(r.body());
  }

  private static String jeton(String utilisateur) throws Exception {
    return poster(
            realm() + "/protocol/openid-connect/token",
            Map.of(
                "grant_type", "password",
                "client_id", "sentinelle-web",
                "username", utilisateur,
                "password", MOT_DE_PASSE,
                "scope", "openid"))
        .get("access_token")
        .asText();
  }

  private static JsonNode revendications(String jeton) throws IOException {
    return new ObjectMapper().readTree(Base64.getUrlDecoder().decode(jeton.split("\\.")[1]));
  }

  private int statut(String url, String jeton) throws Exception {
    return mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton))
        .andReturn()
        .getResponse()
        .getStatus();
  }

  @Test
  @DisplayName("Jeton de l'auditeur : rôle, établissement, audience ; accepté par l'API")
  void auditeur() throws Exception {
    String jeton = jeton("auditeur.demo");
    JsonNode c = revendications(jeton);
    assertThat(c.get("preferred_username").asText()).isEqualTo("auditeur.demo");
    assertThat(c.at("/realm_access/roles").toString()).contains("\"AUDITEUR\"");
    assertThat(c.get("etablissements").isArray()).isTrue();
    assertThat(c.get("etablissements").get(0).asText()).isEqualTo("demo");
    assertThat(c.get("aud").toString()).contains("sentinelle-api");
    assertThat(c.get("exp").asLong() - c.get("iat").asLong()).isEqualTo(300);

    assertThat(statut("/api/v1/etablissements", jeton)).isEqualTo(200);
    assertThat(statut("/api/v1/journal-audit/verification", jeton)).isEqualTo(200);
    assertThat(statut("/api/v1/moi/alertes", jeton)).isEqualTo(403);
    assertThat(statut("/api/v1/etablissements/autre/alertes", jeton)).isEqualTo(403);
  }

  @Test
  @DisplayName("Jeton du professionnel : personne_id ; « Mes alertes » accessible, alertes non")
  void professionnel() throws Exception {
    String jeton = jeton("professionnel.demo");
    assertThat(revendications(jeton).get("personne_id").asText()).isEqualTo("P-INF-01");
    assertThat(statut("/api/v1/moi/alertes", jeton)).isEqualTo(200);
    assertThat(statut("/api/v1/etablissements/demo/alertes", jeton)).isEqualTo(403);
  }

  @Test
  @DisplayName("Un utilisateur par rôle, chacun avec son seul rôle de Sentinelle")
  void unUtilisateurParRole() throws Exception {
    Map<String, String> attendus =
        Map.of(
            "admin.plateforme", "ADMIN_PLATEFORME",
            "admin.demo", "ADMIN_ETABLISSEMENT",
            "dpo.demo", "DPO",
            "rssi.demo", "RSSI");
    for (Map.Entry<String, String> e : attendus.entrySet()) {
      JsonNode c = revendications(jeton(e.getKey()));
      assertThat(
              ConvertisseurJwt.roles(
                  org.springframework.security.oauth2.jwt.Jwt.withTokenValue("x")
                      .header("alg", "none")
                      .claim(
                          "realm_access",
                          new ObjectMapper().convertValue(c.get("realm_access"), Map.class))
                      .build()))
          .as(e.getKey())
          .containsExactly(Role.valueOf(e.getValue()));
    }
  }

  @Test
  @DisplayName("Jeton altéré, ou d'un autre émetteur : 401")
  void jetonsRefuses() throws Exception {
    String jeton = jeton("auditeur.demo");
    String altere =
        jeton.substring(0, jeton.length() - 4) + (jeton.endsWith("AAAA") ? "BBBB" : "AAAA");
    assertThat(statut("/api/v1/etablissements", altere)).isEqualTo(401);

    String maitre =
        poster(
                racine() + "/realms/master/protocol/openid-connect/token",
                Map.of(
                    "grant_type", "password",
                    "client_id", "admin-cli",
                    "username", "admin",
                    "password", "admin-de-test"))
            .get("access_token")
            .asText();
    assertThat(statut("/api/v1/etablissements", maitre)).isEqualTo(401);

    // Le realm importé impose le TOTP par son flux navigateur (docs/07 §2).
    HttpResponse<String> r =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(URI.create(racine() + "/admin/realms/sentinelle"))
                    .header("Authorization", "Bearer " + maitre)
                    .build(),
                HttpResponse.BodyHandlers.ofString());
    JsonNode realm = new ObjectMapper().readTree(r.body());
    assertThat(realm.get("browserFlow").asText()).isEqualTo("sentinelle navigateur");
  }
}
