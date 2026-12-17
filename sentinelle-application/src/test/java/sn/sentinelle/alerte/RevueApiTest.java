package sn.sentinelle.alerte;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.ingestion.IriPivot;
import sn.sentinelle.securite.Jetons;
import sn.sentinelle.securite.Role;
import sn.sentinelle.semantique.Gravite;

/**
 * L5.2 et L5.4 : périmètre de lecture par rôle, circuit de revue complet par l'API, « Mes alertes »
 * et justification. Chaque test a son propre établissement.
 */
class RevueApiTest extends IntegrationTest {

  private static final String INFIRMIER = "P-INF-01";

  @Autowired private EtablissementService etablissements;
  @Autowired private AlerteRepository alertes;
  @Autowired private SentinelleProperties proprietes;

  private String etab;
  private UUID a01;
  private UUID a02;
  private UUID a05;
  private UUID b03;

  @BeforeEach
  void preparer() {
    etab = "revue-" + UUID.randomUUID().toString().substring(0, 8);
    UUID id = etablissements.creer(etab, "Revue", null, null).getId();
    IriPivot iri = IriPivot.pour(proprietes.iriBase(), etab);
    String infirmier = iri.iri("personne", INFIRMIER);
    // A01 et A05 portent sur le même accès (cumul voulu, docs/05 §4).
    a01 = creer(id, "A01", iri.iri("acces", "A-1"), infirmier, TypeSujet.ACCES);
    a05 = creer(id, "A05", iri.iri("acces", "A-1"), infirmier, TypeSujet.ACCES);
    a02 = creer(id, "A02", iri.iri("acces", "A-2"), null, TypeSujet.ACCES);
    b03 = creer(id, "B03", iri.iri("compte", "C-1"), null, TypeSujet.COMPTE);
  }

  private UUID creer(UUID etabId, String code, String sujet, String personne, TypeSujet type) {
    Constat constat =
        new Constat(
            type,
            sujet.substring(sujet.lastIndexOf('/') + 1),
            personne,
            personne == null ? null : "Awa Ndiaye",
            personne == null ? null : "Urgences",
            Instant.parse("2026-11-20T10:00:00Z"),
            "Explication " + code,
            Map.of("code", code, "variables", Map.of("sujet", sujet)));
    return alertes
        .save(new Alerte(etabId, code, sujet, constat, Gravite.ELEVEE, null, DATE_REFERENCE))
        .getId();
  }

  private RequestPostProcessor en(Role role) {
    return Jetons.jeton(role.name().toLowerCase() + ".revue", List.of(role), List.of(etab), null);
  }

  private RequestPostProcessor professionnel(String personneId) {
    return Jetons.jeton(
        "pro." + personneId, List.of(Role.PROFESSIONNEL), List.of(etab), personneId);
  }

  private JsonNode transition(RequestPostProcessor qui, UUID id, String corps, int statut)
      throws Exception {
    return lire(
        mvc.perform(
                post("/api/v1/alertes/{id}/transitions", id)
                    .with(qui)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(corps))
            .andExpect(status().is(statut))
            .andReturn());
  }

  private List<String> codes(RequestPostProcessor qui) throws Exception {
    JsonNode page =
        lire(
            mvc.perform(get("/api/v1/etablissements/{e}/alertes", etab).with(qui))
                .andExpect(status().isOk())
                .andReturn());
    List<String> codes = new ArrayList<>();
    page.get("contenu").forEach(a -> codes.add(a.get("code").asText()));
    assertThat(page.get("total").asInt()).isEqualTo(codes.size());
    return codes;
  }

  @Test
  @DisplayName("L5.2 périmètre : DPO volet A, RSSI volet B + A05/A08, admin B, auditeur tout")
  void perimetre() throws Exception {
    assertThat(codes(en(Role.DPO))).containsExactlyInAnyOrder("A01", "A02", "A05");
    assertThat(codes(en(Role.RSSI))).containsExactlyInAnyOrder("A05", "B03");
    assertThat(codes(en(Role.ADMIN_ETABLISSEMENT))).containsExactly("B03");
    assertThat(codes(en(Role.AUDITEUR))).containsExactlyInAnyOrder("A01", "A02", "A05", "B03");
    // Le filtre de l'utilisateur s'ajoute au périmètre, il ne l'élargit pas.
    mvc.perform(
            get("/api/v1/etablissements/{e}/alertes", etab).with(en(Role.RSSI)).param("volet", "A"))
        .andExpect(jsonPath("$.total").value(1))
        .andExpect(jsonPath("$.contenu[0].code").value("A05"));
    // Export : même périmètre.
    String csv =
        mvc.perform(get("/api/v1/etablissements/{e}/alertes/export", etab).with(en(Role.DPO)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(csv.lines()).hasSize(1 + 3);
    assertThat(csv).doesNotContain("B03");
  }

  @Test
  @DisplayName("Détail : invisible = 404 ; autres codes du sujet limités au périmètre")
  void detail() throws Exception {
    mvc.perform(get("/api/v1/alertes/{id}", a01).with(en(Role.RSSI)))
        .andExpect(status().isNotFound());
    mvc.perform(
            get("/api/v1/alertes/{id}", a01)
                .with(Jetons.jeton("dpo.ailleurs", List.of(Role.DPO), List.of("ailleurs"), null)))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/alertes/{id}", UUID.randomUUID()).with(en(Role.DPO)))
        .andExpect(status().isNotFound());

    mvc.perform(get("/api/v1/alertes/{id}", a05).with(en(Role.DPO)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.autresCodesMemeSujet[0]").value("A01"));
    mvc.perform(get("/api/v1/alertes/{id}", a05).with(en(Role.RSSI)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.autresCodesMemeSujet").isEmpty())
        .andExpect(
            jsonPath("$.actionsPossibles")
                .value(
                    org.hamcrest.Matchers.containsInAnyOrder(
                        "PRENDRE_EN_CHARGE", "CLORE", "COMMENTER", "ASSIGNER")));
    mvc.perform(get("/api/v1/alertes/{id}", a01).with(en(Role.AUDITEUR)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.preuve.code").value("A01"))
        .andExpect(jsonPath("$.actionsPossibles").isEmpty());
  }

  @Test
  @DisplayName(
      "L5.4 circuit complet : prise en charge, justification, réponse, clôture, réouverture")
  void circuitComplet() throws Exception {
    // Prise en charge, puis version périmée.
    JsonNode d =
        transition(en(Role.DPO), a01, "{\"action\":\"PRENDRE_EN_CHARGE\",\"version\":0}", 200);
    assertThat(d.get("statut").asText()).isEqualTo("EN_ANALYSE");
    int version = d.get("version").asInt();
    assertThat(version).isPositive();
    transition(
        en(Role.DPO), a01, "{\"action\":\"COMMENTER\",\"version\":0,\"commentaire\":\"x\"}", 409);
    // Transition invalide depuis EN_ANALYSE.
    transition(
        en(Role.DPO),
        a01,
        "{\"action\":\"ROUVRIR\",\"version\":" + version + ",\"commentaire\":\"x\"}",
        409);
    // Rôle : le RSSI ne voit pas A01 (404), l'auditeur n'a aucune transition (403).
    transition(
        en(Role.RSSI),
        a01,
        "{\"action\":\"COMMENTER\",\"version\":" + version + ",\"commentaire\":\"x\"}",
        404);
    transition(
        en(Role.AUDITEUR),
        a01,
        "{\"action\":\"COMMENTER\",\"version\":" + version + ",\"commentaire\":\"x\"}",
        403);

    d =
        transition(
            en(Role.DPO),
            a01,
            "{\"action\":\"DEMANDER_JUSTIFICATION\",\"version\":"
                + version
                + ",\"commentaire\":\"Merci d'expliquer cet accès du 20/11.\"}",
            200);
    assertThat(d.get("statut").asText()).isEqualTo("JUSTIFICATION_DEMANDEE");
    version = d.get("version").asInt();

    // « Mes alertes » : la personne concernée la voit, sans preuve ; une autre ne la voit pas.
    JsonNode miennes =
        lire(
            mvc.perform(get("/api/v1/moi/alertes").with(professionnel(INFIRMIER)))
                .andExpect(status().isOk())
                .andReturn());
    assertThat(miennes).hasSize(1);
    JsonNode mienne = miennes.get(0);
    assertThat(mienne.get("id").asText()).isEqualTo(a01.toString());
    assertThat(mienne.get("messageDemande").asText())
        .isEqualTo("Merci d'expliquer cet accès du 20/11.");
    assertThat(mienne.has("demandeLe")).isTrue();
    assertThat(mienne.has("preuve")).isFalse();
    assertThat(mienne.has("evenements")).isFalse();
    assertThat(mienne.has("personneNom")).isFalse();
    mvc.perform(get("/api/v1/moi/alertes").with(professionnel("P-MED-01")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isEmpty());
    // Le professionnel ne lit jamais l'alerte elle-même.
    mvc.perform(get("/api/v1/alertes/{id}", a01).with(professionnel(INFIRMIER)))
        .andExpect(status().isForbidden());

    // Réponse : autre personne 403, texte trop court 422, puis réponse acceptée, puis 409.
    String reponse = "{\"texte\":\"Patient transféré aux urgences, j'assurais la relève.\"}";
    mvc.perform(
            post("/api/v1/moi/alertes/{id}/justification", a01)
                .with(professionnel("P-MED-01"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(reponse))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/v1/moi/alertes/{id}/justification", a01)
                .with(professionnel(INFIRMIER))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"texte\":\"court\"}"))
        .andExpect(status().isUnprocessableEntity());
    mvc.perform(
            post("/api/v1/moi/alertes/{id}/justification", a01)
                .with(professionnel(INFIRMIER))
                .contentType(MediaType.APPLICATION_JSON)
                .content(reponse))
        .andExpect(status().isOk());
    mvc.perform(
            post("/api/v1/moi/alertes/{id}/justification", a01)
                .with(professionnel(INFIRMIER))
                .contentType(MediaType.APPLICATION_JSON)
                .content(reponse))
        .andExpect(status().isConflict());

    d = lire(mvc.perform(get("/api/v1/alertes/{id}", a01).with(en(Role.DPO))).andReturn());
    assertThat(d.get("statut").asText()).isEqualTo("JUSTIFICATION_RECUE");
    version = d.get("version").asInt();

    // Clôture : qualification obligatoire, commentaire obligatoire pour un incident.
    transition(en(Role.DPO), a01, "{\"action\":\"CLORE\",\"version\":" + version + "}", 422);
    transition(
        en(Role.DPO),
        a01,
        "{\"action\":\"CLORE\",\"version\":"
            + version
            + ",\"qualification\":\"INCIDENT_CONFIRME\"}",
        422);
    d =
        transition(
            en(Role.DPO),
            a01,
            "{\"action\":\"CLORE\",\"version\":"
                + version
                + ",\"qualification\":\"INCIDENT_CONFIRME\",\"commentaire\":\"Accès sans relation de soin.\"}",
            200);
    assertThat(d.get("statut").asText()).isEqualTo("CLOTUREE");
    assertThat(d.get("qualification").asText()).isEqualTo("INCIDENT_CONFIRME");
    version = d.get("version").asInt();

    // Réouverture : motif obligatoire, qualification effacée.
    transition(en(Role.DPO), a01, "{\"action\":\"ROUVRIR\",\"version\":" + version + "}", 422);
    d =
        transition(
            en(Role.DPO),
            a01,
            "{\"action\":\"ROUVRIR\",\"version\":"
                + version
                + ",\"commentaire\":\"Nouvel élément.\"}",
            200);
    assertThat(d.get("statut").asText()).isEqualTo("EN_ANALYSE");
    assertThat(d.has("qualification")).isFalse();

    // Historique attribué et horodaté (EF-REV-03).
    List<String> historique = new ArrayList<>();
    d.get("evenements")
        .forEach(e -> historique.add(e.get("type").asText() + "/" + e.get("acteur").asText()));
    assertThat(historique)
        .containsExactly(
            "PRISE_EN_CHARGE/dpo.revue",
            "DEMANDE_JUSTIFICATION/dpo.revue",
            "JUSTIFICATION/pro.P-INF-01",
            "CLOTURE/dpo.revue",
            "REOUVERTURE/dpo.revue");
  }

  @Test
  @DisplayName("Assignation, relance, demande impossible sans personne ; A05 traitée par le RSSI")
  void assignationEtVolets() throws Exception {
    JsonNode d =
        transition(
            en(Role.RSSI),
            a05,
            "{\"action\":\"ASSIGNER\",\"version\":0,\"assignee\":\"rssi.adjoint\"}",
            200);
    assertThat(d.get("assigneeA").asText()).isEqualTo("rssi.adjoint");
    assertThat(d.get("statut").asText()).isEqualTo("NOUVELLE");

    d = transition(en(Role.DPO), a02, "{\"action\":\"PRENDRE_EN_CHARGE\",\"version\":0}", 200);
    transition(
        en(Role.DPO),
        a02,
        "{\"action\":\"DEMANDER_JUSTIFICATION\",\"version\":" + d.get("version").asInt() + "}",
        409);

    d = transition(en(Role.RSSI), b03, "{\"action\":\"PRENDRE_EN_CHARGE\",\"version\":0}", 200);
    transition(
        en(Role.DPO),
        b03,
        "{\"action\":\"COMMENTER\",\"version\":"
            + d.get("version").asInt()
            + ",\"commentaire\":\"x\"}",
        404);
  }
}
