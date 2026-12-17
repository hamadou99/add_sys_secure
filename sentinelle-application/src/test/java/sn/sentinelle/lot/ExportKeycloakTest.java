package sn.sentinelle.lot;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.JeuEchantillon;
import sn.sentinelle.ingestion.TypeFichier;
import sn.sentinelle.ingestion.keycloak.AdaptateurKeycloak;
import sn.sentinelle.ingestion.keycloak.LecteurKeycloak;
import sn.sentinelle.securite.KeycloakDeTest;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.WithMockJwt;

/**
 * L7.3 de bout en bout : les utilisateurs du realm {@code hopital} d'un vrai Keycloak sont lus par
 * l'API d'administration (compte de service en lecture seule), convertis en {@code personnes.csv}
 * et {@code comptes.csv} — les mêmes fichiers que depuis l'export du realm — puis déposés dans
 * Sentinelle après les référentiels de l'échantillon : importés sans aucun rejet.
 */
@WithMockJwt(
    roles = {Role.ADMIN_PLATEFORME, Role.ADMIN_ETABLISSEMENT},
    etablissements = {"export-kc"})
class ExportKeycloakTest extends IntegrationTest {

  private static final Path ATTENDUS =
      Path.of("..", "sentinelle-ingestion", "src", "test", "resources", "keycloak");

  @Test
  @DisplayName("Keycloak (API d'administration) → pivot → lots importés sans rejet")
  void deKeycloakALIngestion() throws Exception {
    JsonNode realm =
        new LecteurKeycloak(
                KeycloakDeTest.racine(),
                "hopital",
                "sentinelle-export",
                KeycloakDeTest.SECRET_EXPORT)
            .lire();
    AdaptateurKeycloak.Resultat r =
        AdaptateurKeycloak.convertir(
            realm,
            new AdaptateurKeycloak.Options("annuaire", "role_", Set.of("role_admin_systeme")));

    assertThat(r.personnesCsv())
        .isEqualTo(
            Files.readString(ATTENDUS.resolve("personnes-attendues.csv"), StandardCharsets.UTF_8));
    assertThat(r.comptesCsv())
        .isEqualTo(
            Files.readString(ATTENDUS.resolve("comptes-attendus.csv"), StandardCharsets.UTF_8));

    JeuEchantillon jeu = new JeuEchantillon(mvc, json);
    jeu.creerEtablissement("export-kc");
    for (TypeFichier type :
        Set.of(TypeFichier.SERVICES, TypeFichier.ROLES, TypeFichier.SYSTEMES).stream()
            .sorted()
            .toList()) {
      String id =
          jeu.deposer("export-kc", type.name(), type.chemin(), JeuEchantillon.fichier(type));
      assertThat(jeu.attendreLot("export-kc", id).get("statut").asText()).isEqualTo("IMPORTE");
    }
    JsonNode personnes =
        jeu.attendreLot(
            "export-kc", jeu.deposer("export-kc", "PERSONNES", "personnes.csv", r.personnesCsv()));
    JsonNode comptes =
        jeu.attendreLot(
            "export-kc", jeu.deposer("export-kc", "COMPTES", "comptes.csv", r.comptesCsv()));
    assertThat(personnes.get("statut").asText()).as(personnes.toString()).isEqualTo("IMPORTE");
    assertThat(personnes.get("nbLignes").asInt()).isEqualTo(5);
    assertThat(comptes.get("statut").asText()).as(comptes.toString()).isEqualTo("IMPORTE");
    assertThat(comptes.get("nbRejets").asInt()).isZero();
  }
}
