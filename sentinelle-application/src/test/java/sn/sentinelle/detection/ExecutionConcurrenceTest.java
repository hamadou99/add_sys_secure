package sn.sentinelle.detection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.JeuEchantillon;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.WithMockJwt;

/** L3.6 : une exécution à la fois par établissement ; la seconde demande reçoit 409. */
@WithMockJwt(
    nom = "admin.conc",
    roles = {Role.ADMIN_PLATEFORME, Role.ADMIN_ETABLISSEMENT},
    etablissements = {"conc-a", "conc-b", "conc-planifie", "conc-occupe"})
class ExecutionConcurrenceTest extends IntegrationTest {

  @Autowired private VerrouExecution verrou;
  @Autowired private ExecutionDetectionRepository executions;
  @Autowired private ExecutionService service;
  @Autowired private EtablissementService etablissements;

  @Test
  @DisplayName("CA lot 3 : pendant une exécution en cours, une seconde demande reçoit 409")
  void secondeExecutionRefusee() throws Exception {
    JeuEchantillon jeu = new JeuEchantillon(mvc, json);
    jeu.creerEtablissement("conc-a");
    jeu.creerEtablissement("conc-b");

    // Une exécution tient le verrou de « conc-a » (même verrou que l'API, autre connexion).
    try (VerrouExecution.Verrou enCours = verrou.tenter("conc-a").orElseThrow()) {
      mvc.perform(post("/api/v1/etablissements/conc-a/executions"))
          .andExpect(status().isConflict())
          .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
          .andExpect(
              jsonPath("$.detail")
                  .value("Une exécution est déjà en cours pour l'établissement « conc-a »."));
      assertThat(verrou.tenter("conc-a")).isEmpty();

      // Les autres établissements ne sont pas bloqués.
      JsonNode autre =
          lire(
              mvc.perform(post("/api/v1/etablissements/conc-b/executions"))
                  .andExpect(status().isAccepted())
                  .andReturn());
      attendreFin("conc-b", autre.get("id").asText());
    }

    // Verrou libéré : l'exécution passe, puis le verrou est rendu à la fin.
    JsonNode lancee =
        lire(
            mvc.perform(post("/api/v1/etablissements/conc-a/executions"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.statut").value("EN_COURS"))
                .andExpect(jsonPath("$.declencheePar").value("admin.conc"))
                .andReturn());
    JsonNode finie = attendreFin("conc-a", lancee.get("id").asText());
    assertThat(finie.get("statut").asText()).isEqualTo("TERMINEE");
    attendre(
        () -> verrou.tenter("conc-a"),
        v -> {
          v.ifPresent(VerrouExecution.Verrou::close);
          return v.isPresent();
        });

    mvc.perform(get("/api/v1/etablissements/conc-a/executions"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(lancee.get("id").asText()));
    mvc.perform(get("/api/v1/etablissements/conc-b/executions/{id}", lancee.get("id").asText()))
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("EF-DET-01 le planificateur lance une exécution par établissement, sans doublon")
  void planification() throws Exception {
    JeuEchantillon jeu = new JeuEchantillon(mvc, json);
    jeu.creerEtablissement("conc-planifie");
    jeu.creerEtablissement("conc-occupe");
    // Le planificateur ne voit ici que ces deux établissements (pas ceux des autres classes).
    EtablissementService deuxEtablissements = Mockito.mock(EtablissementService.class);
    Mockito.when(deuxEtablissements.lister())
        .thenReturn(
            List.of(
                etablissements.trouver("conc-planifie"), etablissements.trouver("conc-occupe")));

    try (VerrouExecution.Verrou enCours = verrou.tenter("conc-occupe").orElseThrow()) {
      new PlanificateurDetection(deuxEtablissements, service).planifier();
    }

    List<ExecutionDetection> planifiees =
        executions.findAll().stream()
            .filter(e -> e.getDeclencheePar().equals(ExecutionDetection.PLANIFICATEUR))
            .toList();
    assertThat(planifiees)
        .singleElement()
        .extracting(ExecutionDetection::getEtablissementId)
        .isEqualTo(etablissements.trouver("conc-planifie").getId());
    attendreFin("conc-planifie", planifiees.getFirst().getId().toString());
  }

  private JsonNode attendreFin(String etab, String id) {
    return attendre(
        () -> {
          try {
            return lire(
                mvc.perform(get("/api/v1/etablissements/{etab}/executions/{id}", etab, id))
                    .andExpect(status().isOk())
                    .andReturn());
          } catch (Exception e) {
            throw new IllegalStateException(e);
          }
        },
        e -> !e.get("statut").asText().equals("EN_COURS"));
  }
}
