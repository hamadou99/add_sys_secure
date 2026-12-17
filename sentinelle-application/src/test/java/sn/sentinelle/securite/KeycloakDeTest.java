package sn.sentinelle.securite;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;

/**
 * Un seul Keycloak 26 pour tous les tests qui en ont besoin, démarré à la première utilisation :
 *
 * <ul>
 *   <li>realm {@code sentinelle} : {@code deploy/keycloak/realm-sentinelle.json}, avec le flux «
 *       mot de passe » ouvert pour {@code sentinelle-web} et sans action imposée aux utilisateurs
 *       de démonstration (pour obtenir des jetons sans navigateur) ;
 *   <li>realm {@code hopital} : IAM fictif d'un hôpital ({@code
 *       sentinelle-ingestion/src/test/resources/keycloak/realm-hopital.json}), source de
 *       l'adaptateur L7.3.
 * </ul>
 */
public final class KeycloakDeTest {

  static final String MOT_DE_PASSE = "demo-a-changer";
  public static final String SECRET_ANNUAIRE = "secret-annuaire-de-test";
  public static final String SECRET_EXPORT = "secret-export-de-test";

  private static final Path REALM = Path.of("..", "deploy", "keycloak", "realm-sentinelle.json");
  private static final Path HOPITAL =
      Path.of(
          "..",
          "sentinelle-ingestion",
          "src",
          "test",
          "resources",
          "keycloak",
          "realm-hopital.json");

  private static final GenericContainer<?> KEYCLOAK =
      new GenericContainer<>("keycloak/keycloak:26.0")
          .withCommand("start-dev", "--import-realm", "--http-relative-path=/auth")
          .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", "admin")
          .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", "admin-de-test")
          .withEnv("SENTINELLE_ANNUAIRE_SECRET", SECRET_ANNUAIRE)
          .withCopyToContainer(
              Transferable.of(realmSentinelle()), "/opt/keycloak/data/import/realm-sentinelle.json")
          .withCopyToContainer(
              Transferable.of(lire(HOPITAL)), "/opt/keycloak/data/import/realm-hopital.json")
          .withExposedPorts(8080)
          .waitingFor(
              Wait.forHttp("/auth/realms/hopital")
                  .forStatusCode(200)
                  .withStartupTimeout(Duration.ofMinutes(4)));

  private KeycloakDeTest() {}

  public static synchronized void demarrer() {
    if (!KEYCLOAK.isRunning()) {
      KEYCLOAK.start();
    }
  }

  /** URL de Keycloak, contexte compris ({@code http://hôte:port/auth}). */
  public static String racine() {
    demarrer();
    return "http://" + KEYCLOAK.getHost() + ":" + KEYCLOAK.getMappedPort(8080) + "/auth";
  }

  private static byte[] lire(Path p) {
    try {
      return Files.readAllBytes(p);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static byte[] realmSentinelle() {
    try {
      ObjectMapper json = new ObjectMapper();
      ObjectNode realm = (ObjectNode) json.readTree(lire(REALM));
      for (JsonNode client : realm.get("clients")) {
        if (client.get("clientId").asText().equals("sentinelle-web")) {
          ((ObjectNode) client).put("directAccessGrantsEnabled", true);
        }
      }
      for (JsonNode utilisateur : realm.get("users")) {
        ((ObjectNode) utilisateur).remove("requiredActions");
        for (JsonNode cred : utilisateur.path("credentials")) {
          ((ObjectNode) cred).put("temporary", false);
        }
      }
      return json.writeValueAsBytes(realm);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
