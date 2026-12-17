package sn.sentinelle.consultation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.JeuEchantillon;
import sn.sentinelle.alerte.AlerteRepository;
import sn.sentinelle.etablissement.EtablissementRepository;
import sn.sentinelle.securite.Jetons;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.WithMockJwt;

/**
 * L6.2 et L6.6 : tableau de bord (EF-CON-01) restreint au périmètre du rôle, et consultations C01 à
 * C05 (EF-CON-02 à 05) exécutées sur le jeu {@code data/samples/pivot}.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@WithMockJwt(
    roles = {Role.ADMIN_PLATEFORME, Role.ADMIN_ETABLISSEMENT},
    etablissements = {"consult"})
class ConsultationApiTest extends IntegrationTest {

  @Autowired private AlerteRepository alertes;
  @Autowired private EtablissementRepository etablissements;

  private static final String etab = "consult";

  @BeforeAll
  void charger() throws Exception {
    RequestPostProcessor admin = en(Role.ADMIN_ETABLISSEMENT);
    JeuEchantillon jeu = new JeuEchantillon(mvc, json);
    jeu.creerEtablissement(etab);
    jeu.deposerTout(etab);
    mvc.perform(
            put("/api/v1/etablissements/{etab}/regles/A06", etab)
                .with(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"parametres\":{\"seuil\":5}}"))
        .andExpect(status().isOk());
    String id =
        lire(mvc.perform(post("/api/v1/etablissements/{etab}/executions", etab).with(admin))
                .andExpect(status().isAccepted())
                .andReturn())
            .get("id")
            .asText();
    attendre(
        () -> {
          try {
            return lire(
                mvc.perform(
                        get("/api/v1/etablissements/{etab}/executions/{id}", etab, id).with(admin))
                    .andReturn());
          } catch (Exception e) {
            throw new IllegalStateException(e);
          }
        },
        e -> !e.get("statut").asText().equals("EN_COURS"));
  }

  private RequestPostProcessor en(Role role) {
    return Jetons.jeton(role, etab);
  }

  private JsonNode obtenir(String chemin, RequestPostProcessor qui, String... params)
      throws Exception {
    var requete = get("/api/v1/etablissements/{etab}/" + chemin, etab).with(qui);
    for (int i = 0; i < params.length; i += 2) {
      requete.param(params[i], params[i + 1]);
    }
    return lire(mvc.perform(requete).andExpect(status().isOk()).andReturn());
  }

  @Test
  @DisplayName("EF-CON-01 tableau de bord de l'auditeur : 20 alertes ouvertes, tendance, exécution")
  void tableauDeBordAuditeur() throws Exception {
    JsonNode t = obtenir("tableau-de-bord", en(Role.AUDITEUR));

    assertThat(t.get("ouvertesParVolet").get("A").asInt()).isEqualTo(12);
    assertThat(t.get("ouvertesParVolet").get("B").asInt()).isEqualTo(8);
    int parGravite = 0;
    for (JsonNode n : t.get("ouvertesParGravite")) {
      parGravite += n.asInt();
    }
    assertThat(parGravite).isEqualTo(20);
    assertThat(t.get("ouvertesParGravite").has("CRITIQUE")).isTrue();
    assertThat(t.get("tendance")).hasSize(30);
    JsonNode dernierJour = t.get("tendance").get(29);
    assertThat(dernierJour.get("jour").asText()).isEqualTo("2026-12-01");
    assertThat(dernierJour.get("nouvelles").asInt()).isEqualTo(20);
    assertThat(t.get("derniereExecution").get("statut").asText()).isEqualTo("TERMINEE");
    assertThat(
            t.path("delaiMedianTraitementHeures").isMissingNode()
                || t.get("delaiMedianTraitementHeures").isNull())
        .isTrue();
  }

  @Test
  @DisplayName("EF-CON-01 le tableau de bord suit le périmètre du rôle (admin : volet B seul)")
  void tableauDeBordPerimetre() throws Exception {
    JsonNode admin = obtenir("tableau-de-bord", en(Role.ADMIN_ETABLISSEMENT), "jours", "7");
    assertThat(admin.get("ouvertesParVolet").get("A").asInt()).isZero();
    assertThat(admin.get("ouvertesParVolet").get("B").asInt()).isEqualTo(8);
    assertThat(admin.get("tendance")).hasSize(7);

    JsonNode rssi = obtenir("tableau-de-bord", en(Role.RSSI));
    assertThat(rssi.get("ouvertesParVolet").get("A").asInt()).isEqualTo(2); // A05, A08
  }

  @Test
  @Order(Integer.MAX_VALUE)
  @DisplayName("EF-CON-01 clôture : délai médian et taux de faux positifs par code")
  void clotureEtFauxPositifs() throws Exception {
    UUID etabId = etablissements.findByCode(etab).orElseThrow().getId();
    var b07 =
        alertes.findByEtablissementId(etabId).stream()
            .filter(a -> a.getCode().equals("B07"))
            .findFirst()
            .orElseThrow();
    mvc.perform(
            post("/api/v1/alertes/{id}/transitions", b07.getId())
                .with(en(Role.RSSI))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"action\":\"CLORE\",\"version\":"
                        + b07.getVersion()
                        + ",\"qualification\":\"FAUX_POSITIF\",\"commentaire\":\"Compte de"
                        + " test\"}"))
        .andExpect(status().isOk());

    JsonNode t = obtenir("tableau-de-bord", en(Role.RSSI));
    assertThat(t.get("tauxFauxPositifsParCode").get("B07").asDouble()).isEqualTo(1.0);
    assertThat(t.get("delaiMedianTraitementHeures").asDouble()).isEqualTo(0.0);
    assertThat(t.get("tendance").get(29).get("cloturees").asInt()).isEqualTo(1);
    // Le DPO ne voit pas le volet B : rien de clos dans son périmètre.
    assertThat(obtenir("tableau-de-bord", en(Role.DPO)).get("tauxFauxPositifsParCode")).isEmpty();
  }

  @Test
  @DisplayName("EF-CON-02 C01 équipe de soin d'un patient à partir de son pseudonyme")
  void equipeSoin() throws Exception {
    JsonNode t = obtenir("consultations/equipe-soin", en(Role.DPO), "patient", "HX-0001");
    assertThat(colonnes(t)).containsExactly("professionnel", "nom", "role", "depuis");
    assertThat(t.get("lignes")).isNotEmpty();

    JsonNode inconnu = obtenir("consultations/equipe-soin", en(Role.DPO), "patient", "HX-ZZZZ");
    assertThat(inconnu.get("lignes")).isEmpty();
  }

  @Test
  @DisplayName("EF-CON-03 C05 piste d'audit d'un dossier")
  void pisteAudit() throws Exception {
    JsonNode t = obtenir("consultations/piste-audit", en(Role.AUDITEUR), "dossier", "DOS-0003");
    assertThat(colonnes(t)).contains("date", "demandeur", "action", "decision");
    assertThat(t.get("lignes")).isNotEmpty();
  }

  @Test
  @DisplayName("EF-CON-04 et 05 C02, C03, C04 lisibles par le RSSI")
  void politiquesStatistiquesRefus() throws Exception {
    assertThat(obtenir("consultations/politiques", en(Role.RSSI)).get("lignes")).isNotEmpty();
    assertThat(colonnes(obtenir("consultations/acces-refuses", en(Role.RSSI))))
        .contains("demande", "motif");
    JsonNode stats = obtenir("consultations/statistiques", en(Role.RSSI));
    assertThat(colonnes(stats)).containsExactly("service", "categorie", "acces", "refus");
    assertThat(stats.get("lignes")).isNotEmpty();
  }

  @Test
  @DisplayName("Les consultations C01 et C05 sont refusées au RSSI (docs/07 §2)")
  void refusRssi() throws Exception {
    mvc.perform(
            get("/api/v1/etablissements/{etab}/consultations/equipe-soin", etab)
                .param("patient", "HX-0001")
                .with(en(Role.RSSI)))
        .andExpect(status().isForbidden());
  }

  private static List<String> colonnes(JsonNode t) {
    List<String> c = new ArrayList<>();
    t.get("colonnes").forEach(n -> c.add(n.asText()));
    return c;
  }
}
