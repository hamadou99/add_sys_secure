package sn.sentinelle.conformite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.alerte.Alerte;
import sn.sentinelle.alerte.AlerteRepository;
import sn.sentinelle.alerte.Constat;
import sn.sentinelle.alerte.EvenementAlerte;
import sn.sentinelle.alerte.EvenementAlerteRepository;
import sn.sentinelle.alerte.Qualification;
import sn.sentinelle.alerte.StatutAlerte;
import sn.sentinelle.alerte.TypeEvenement;
import sn.sentinelle.alerte.TypeSujet;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.ingestion.IriPivot;
import sn.sentinelle.journal.JournalAuditService;
import sn.sentinelle.securite.Jetons;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.Utilisateur;
import sn.sentinelle.semantique.Gravite;

/**
 * L7.2 : rapport de conformité de novembre 2026 (l'horloge des tests est au 1er décembre) sur un
 * historique d'alertes construit à la main : compteurs reconstitués depuis l'historique, périmètre
 * du rôle, délais, incidents ; document HTML autonome, échappé, journalisé.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RapportConformiteTest extends IntegrationTest {

  private static final String ETAB = "rapport";
  private static final LocalDate DEBUT = LocalDate.parse("2026-11-01");
  private static final LocalDate FIN = LocalDate.parse("2026-11-30");

  @Autowired private EtablissementService etablissements;
  @Autowired private AlerteRepository alertes;
  @Autowired private EvenementAlerteRepository evenements;
  @Autowired private SentinelleProperties proprietes;
  @Autowired private RapportConformiteService service;
  @Autowired private JournalAuditService journal;
  @Autowired private JdbcTemplate jdbc;

  private UUID etabId;
  private IriPivot iri;

  @BeforeAll
  void historique() {
    etabId = etablissements.creer(ETAB, "Hôpital <Principal> & Cie", null, null).getId();
    iri = IriPivot.pour(proprietes.iriBase(), ETAB);
    // a1 : A01 créée et traitée en novembre (justification en 24 h, clôture LEGITIME à 72 h).
    UUID a1 = alerte("A01", "A-1", Gravite.ELEVEE, "2026-11-05T10:00:00Z", "Urgences");
    evt(a1, TypeEvenement.CREATION, "2026-11-05T10:00:00Z", null);
    evt(a1, TypeEvenement.DEMANDE_JUSTIFICATION, "2026-11-06T10:00:00Z", "Expliquez");
    evt(a1, TypeEvenement.RELANCE, "2026-11-06T18:00:00Z", null);
    evt(a1, TypeEvenement.JUSTIFICATION, "2026-11-07T10:00:00Z", "Remplacement");
    evt(a1, TypeEvenement.CLOTURE, "2026-11-08T10:00:00Z", "[LEGITIME] Justifié");
    // a2 : A07 critique, incident confirmé en 24 h.
    UUID a2 = alerte("A07", "A-2", Gravite.CRITIQUE, "2026-11-10T00:00:00Z", "Médecine interne");
    evt(a2, TypeEvenement.CREATION, "2026-11-10T00:00:00Z", null);
    evt(
        a2,
        TypeEvenement.CLOTURE,
        "2026-11-11T00:00:00Z",
        "[INCIDENT_CONFIRME] Consultation après le départ, confirmée par le chef de service <b>");
    // a3 : A05 d'octobre, toujours ouverte.
    UUID a3 = alerte("A05", "A-3", Gravite.CRITIQUE, "2026-10-20T00:00:00Z", "DSI");
    evt(a3, TypeEvenement.CREATION, "2026-10-20T00:00:00Z", null);
    // a4 : B03 de novembre (hors périmètre du DPO).
    UUID a4 = alerte("B03", "C-1", Gravite.ELEVEE, "2026-11-20T00:00:00Z", null);
    evt(a4, TypeEvenement.CREATION, "2026-11-20T00:00:00Z", null);
    // a5 : A04 close en octobre, rouverte par une détection en novembre.
    UUID a5 = alerte("A04", "A-5", Gravite.MOYENNE, "2026-10-01T00:00:00Z", "Pédiatrie");
    evt(a5, TypeEvenement.CREATION, "2026-10-01T00:00:00Z", null);
    evt(a5, TypeEvenement.CLOTURE, "2026-10-15T00:00:00Z", "[FAUX_POSITIF]");
    evt(a5, TypeEvenement.REDETECTION, "2026-11-25T00:00:00Z", null);
    // a6 : créée après la période.
    UUID a6 = alerte("A01", "A-6", Gravite.ELEVEE, "2026-12-01T00:00:00Z", "Urgences");
    evt(a6, TypeEvenement.CREATION, "2026-12-01T00:00:00Z", null);
    // Un lot et une exécution en novembre, un lot en décembre.
    lot("ACCES", "2026-11-03T08:00:00Z", 1000, 12, "IMPORTE_AVEC_REJETS");
    lot("ACCES", "2026-11-04T08:00:00Z", 10, 10, "REFUSE");
    lot("PERSONNES", "2026-12-01T08:00:00Z", 50, 0, "IMPORTE");
    jdbc.update(
        "INSERT INTO execution_detection (id, etablissement_id, declenchee_par, statut, debut, fin)"
            + " VALUES (?, ?, 'planificateur', 'TERMINEE', ?, ?)",
        UUID.randomUUID(),
        etabId,
        Timestamp.from(Instant.parse("2026-11-03T09:00:00Z")),
        Timestamp.from(Instant.parse("2026-11-03T09:01:00Z")));
  }

  private UUID alerte(String code, String sujet, Gravite g, String creee, String service) {
    String personne = service == null ? null : iri.iri("personne", "P-" + sujet);
    Constat c =
        new Constat(
            code.startsWith("B") ? TypeSujet.COMPTE : TypeSujet.ACCES,
            sujet,
            personne,
            personne == null ? null : "Awa Ndiaye",
            service,
            Instant.parse(creee).minusSeconds(3600),
            "Explication " + code + " sur HX-0123456789abcdef",
            Map.of("code", code));
    return alertes
        .save(new Alerte(etabId, code, iri.iri("acces", sujet), c, g, null, Instant.parse(creee)))
        .getId();
  }

  private void evt(UUID alerte, TypeEvenement type, String quand, String contenu) {
    evenements.save(
        new EvenementAlerte(
            alerte,
            type,
            "dpo.rapport",
            Instant.parse(quand),
            contenu,
            null,
            StatutAlerte.NOUVELLE));
  }

  private void lot(String type, String recu, int lignes, int rejets, String statut) {
    jdbc.update(
        "INSERT INTO lot_ingestion (id, etablissement_id, type_fichier, nom_fichier, empreinte_sha256,"
            + " statut, nb_lignes, nb_rejets, depose_par, recu_le) VALUES (?, ?, ?, 'f.csv', ?, ?,"
            + " ?, ?, 'admin', ?)",
        UUID.randomUUID(),
        etabId,
        type,
        UUID.randomUUID().toString().replace("-", "") + "0".repeat(32),
        statut,
        lignes,
        rejets,
        Timestamp.from(Instant.parse(recu)));
  }

  private static Utilisateur en(Role role) {
    return new Utilisateur(
        role.name().toLowerCase(), java.util.Set.of(role), java.util.Set.of(ETAB), null);
  }

  private RequestPostProcessor jeton(Role role) {
    return Jetons.jeton(role.name().toLowerCase() + ".rapport", List.of(role), List.of(ETAB), null);
  }

  @Test
  @DisplayName("DPO : compteurs du volet A reconstitués depuis l'historique")
  void compteursDuDpo() {
    RapportConformite r = service.calculer(ETAB, DEBUT, FIN, en(Role.DPO));

    assertThat(r.perimetre()).isEqualTo("Alertes du volet A");
    assertThat(r.nouvellesParGravite())
        .containsEntry(Gravite.CRITIQUE, 1)
        .containsEntry(Gravite.ELEVEE, 1)
        .containsEntry(Gravite.MOYENNE, 1)
        .containsEntry(Gravite.FAIBLE, 0);
    assertThat(r.clotureesParQualification())
        .containsEntry(Qualification.LEGITIME, 1)
        .containsEntry(Qualification.INCIDENT_CONFIRME, 1)
        .containsEntry(Qualification.FAUX_POSITIF, 0);
    assertThat(r.ouvertesAuDebut()).as("a3 (a5 est close au 1er novembre)").isEqualTo(1);
    assertThat(r.ouvertesALaFin()).as("a3 et a5 rouverte").isEqualTo(2);
    assertThat(r.delaiTraitement()).isEqualTo(new RapportConformite.Delais(2, 48.0, 72.0));
    assertThat(r.justificationsDemandees()).isEqualTo(1);
    assertThat(r.relances()).isEqualTo(1);
    assertThat(r.justificationsRecues()).isEqualTo(1);
    assertThat(r.delaiReponse()).isEqualTo(new RapportConformite.Delais(1, 24.0, 24.0));
    assertThat(r.parCode())
        .extracting(RapportConformite.LigneCode::code)
        .containsExactly("A01", "A04", "A05", "A07");
    assertThat(r.incidents()).hasSize(1);
    RapportConformite.Incident i = r.incidents().get(0);
    assertThat(i.code()).isEqualTo("A07");
    assertThat(i.sujet()).isEqualTo("A-2");
    assertThat(i.service()).isEqualTo("Médecine interne");
    assertThat(i.cloturePar()).isEqualTo("dpo.rapport");
    assertThat(i.commentaire()).startsWith("Consultation après le départ");
    assertThat(r.volumes()).containsExactly(new RapportConformite.Volume("ACCES", 2, 1010, 22, 1));
    assertThat(r.executions()).isEqualTo(new RapportConformite.Executions(1, 1, 0));
    assertThat(r.journal().integre()).isTrue();
  }

  @Test
  @DisplayName("Auditeur : tout le périmètre (B03 en plus)")
  void perimetreAuditeur() {
    RapportConformite r = service.calculer(ETAB, DEBUT, FIN, en(Role.AUDITEUR));
    assertThat(r.nouvelles()).isEqualTo(4);
    assertThat(r.ouvertesALaFin()).isEqualTo(3);
    assertThat(r.parCode()).extracting(RapportConformite.LigneCode::code).contains("B03");
  }

  @Test
  @DisplayName("Période par défaut : le mois civil précédent")
  void periodeParDefaut() {
    RapportConformite r = service.calculer(ETAB, null, null, en(Role.DPO));
    assertThat(r.debut()).isEqualTo(DEBUT);
    assertThat(r.fin()).isEqualTo(FIN);
  }

  @Test
  @DisplayName("API : HTML autonome, échappé, sans pseudonyme ni nom, journalisé")
  void documentHtml() throws Exception {
    MvcResult res =
        mvc.perform(
                get("/api/v1/etablissements/{etab}/rapport-conformite", ETAB)
                    .param("debut", "2026-11-01")
                    .param("fin", "2026-11-30")
                    .with(jeton(Role.DPO)))
            .andExpect(status().isOk())
            .andReturn();
    assertThat(res.getResponse().getContentType()).isEqualTo("text/html;charset=UTF-8");
    assertThat(res.getResponse().getHeader("Content-Security-Policy"))
        .startsWith("default-src 'none'");
    assertThat(res.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
    assertThat(res.getResponse().getHeader("Content-Disposition"))
        .contains("rapport-conformite-rapport-2026-11-01_2026-11-30.html");
    String html = res.getResponse().getContentAsString(StandardCharsets.UTF_8);
    assertThat(html)
        .startsWith("<!DOCTYPE html>")
        .contains("Rapport de conformité des accès")
        .contains("Hôpital &lt;Principal&gt; &amp; Cie, novembre 2026")
        .contains("confirmée par le chef de service &lt;b&gt;")
        .contains("Chaîne du journal d'audit intègre")
        .doesNotContain("<script")
        .doesNotContain("http://")
        .doesNotContain("https://")
        .doesNotContain("HX-")
        .doesNotContain("Awa Ndiaye")
        .doesNotContain("B03");
    assertThat(
            journal.lister(List.of(ETAB), "dpo.rapport", null, 0, 50).contenu().stream()
                .anyMatch(e -> e.action().equals("RAPPORT_CONFORMITE")))
        .isTrue();
  }

  @Test
  @DisplayName("Période invalide : 422 ; rôle sans rapport : 403")
  void refus() throws Exception {
    mvc.perform(
            get("/api/v1/etablissements/{etab}/rapport-conformite", ETAB)
                .param("debut", "2026-11-30")
                .param("fin", "2026-11-01")
                .with(jeton(Role.DPO)))
        .andExpect(status().isUnprocessableEntity());
    mvc.perform(
            get("/api/v1/etablissements/{etab}/rapport-conformite", ETAB)
                .param("debut", "2025-01-01")
                .param("fin", "2026-11-30")
                .with(jeton(Role.DPO)))
        .andExpect(status().isUnprocessableEntity());
    mvc.perform(
            get("/api/v1/etablissements/{etab}/rapport-conformite", ETAB)
                .with(jeton(Role.ADMIN_ETABLISSEMENT)))
        .andExpect(status().isForbidden());
  }
}
