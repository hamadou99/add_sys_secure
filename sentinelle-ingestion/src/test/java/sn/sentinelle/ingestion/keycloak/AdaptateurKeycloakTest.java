package sn.sentinelle.ingestion.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * L7.3 : un export de realm Keycloak donne exactement les {@code personnes.csv} et {@code
 * comptes.csv} attendus. Le même realm, lu en direct par l'API d'administration d'un vrai Keycloak,
 * doit donner les mêmes fichiers ({@code ExportKeycloakTest} dans l'application).
 */
class AdaptateurKeycloakTest {

  static final Path DOSSIER = Path.of("src", "test", "resources", "keycloak");
  static final Path REALM = DOSSIER.resolve("realm-hopital.json");
  static final AdaptateurKeycloak.Options OPTIONS =
      new AdaptateurKeycloak.Options("annuaire", "role_", Set.of("role_admin_systeme"));

  static String attendu(String fichier) throws Exception {
    return Files.readString(DOSSIER.resolve(fichier), StandardCharsets.UTF_8);
  }

  @Test
  @DisplayName("Export de realm → personnes.csv et comptes.csv attendus, avec avertissements")
  void exportDeRealm() throws Exception {
    JsonNode realm = new ObjectMapper().readTree(REALM.toFile());

    AdaptateurKeycloak.Resultat r = AdaptateurKeycloak.convertir(realm, OPTIONS);

    assertThat(r.personnesCsv()).isEqualTo(attendu("personnes-attendues.csv"));
    assertThat(r.comptesCsv()).isEqualTo(attendu("comptes-attendus.csv"));
    assertThat(r.avertissements())
        .containsExactly(
            "Utilisateur « acisse » : date_arrivee ignorée (UTC « Z » attendu) : 2024-05-02",
            "Utilisateur « stagiaire » écarté : aucun service (attribut service_id ou groupe).");
  }

  @Test
  @DisplayName("Rôles effectifs : directs, par groupe (et groupe parent), par rôle composite")
  void rolesEffectifs() throws Exception {
    String realm =
        """
        {"roles":{"realm":[{"name":"chef","composite":true,
                             "composites":{"realm":["role_medecin","role_x"]}}]},
         "groups":[{"name":"h","path":"/h","realmRoles":["role_auditeur"],
                    "subGroups":[{"name":"svc","path":"/h/svc"}]}],
         "users":[{"username":"u","realmRoles":["chef","autre"],"groups":["/h/svc"]}]}
        """;
    AdaptateurKeycloak.Resultat r =
        AdaptateurKeycloak.convertir(
            new ObjectMapper().readTree(realm),
            new AdaptateurKeycloak.Options("annuaire", null, Set.of("role_x")));
    assertThat(r.personnes().get(0))
        .containsEntry("personne_id", "u")
        .containsEntry("nom", "u")
        .containsEntry("service_id", "svc")
        .containsEntry("roles", "role_auditeur|role_medecin|role_x");
    assertThat(r.comptes().get(0)).containsEntry("privilegie", "true");
  }

  @Test
  @DisplayName("Ligne de commande : fichiers écrits, utilisateurs séparés fusionnés")
  void ligneDeCommande(@TempDir Path sortie) throws Exception {
    // kc.sh export --users different_files : utilisateurs dans un fichier à part.
    ObjectMapper json = new ObjectMapper();
    JsonNode realm = json.readTree(REALM.toFile());
    Path sansUtilisateurs = sortie.resolve("hopital-realm.json");
    Path utilisateurs = sortie.resolve("hopital-users-0.json");
    json.writeValue(
        utilisateurs.toFile(), json.createObjectNode().set("users", realm.get("users")));
    json.writeValue(sansUtilisateurs.toFile(), ((ObjectNode) realm.deepCopy()).without("users"));
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();

    int code =
        ExportKeycloak.executer(
            new String[] {
              "--fichier", sansUtilisateurs.toString(),
              "--fichier", utilisateurs.toString(),
              "--systeme", "annuaire",
              "--roles-privilegies", "role_admin_systeme",
              "--sortie", sortie.resolve("pivot").toString()
            },
            null,
            new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8));

    assertThat(code).isZero();
    assertThat(Files.readString(sortie.resolve("pivot/personnes.csv")))
        .isEqualTo(attendu("personnes-attendues.csv"));
    assertThat(Files.readString(sortie.resolve("pivot/comptes.csv")))
        .isEqualTo(attendu("comptes-attendus.csv"));
    assertThat(out.toString(StandardCharsets.UTF_8)).startsWith("5 personne(s), 5 compte(s)");
    assertThat(err.toString(StandardCharsets.UTF_8)).contains("« stagiaire » écarté");
  }

  @Test
  @DisplayName("Ligne de commande : options invalides, système ou secret manquant")
  void erreurs() {
    PrintStream rien = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
    assertThat(ExportKeycloak.executer(new String[] {"--inconnue", "x"}, null, rien, rien))
        .isEqualTo(2);
    assertThat(ExportKeycloak.executer(new String[] {"--systeme", "annuaire"}, null, rien, rien))
        .isEqualTo(2);
    assertThat(
            ExportKeycloak.executer(
                new String[] {"--url", "http://localhost:1/auth", "--systeme", "a"},
                null,
                rien,
                rien))
        .isEqualTo(2);
    assertThat(
            ExportKeycloak.executer(new String[] {"--fichier", REALM.toString()}, null, rien, rien))
        .isEqualTo(1);
    assertThatThrownBy(() -> new AdaptateurKeycloak.Options(" ", null, Set.of()))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
