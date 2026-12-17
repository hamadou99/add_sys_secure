package sn.sentinelle.journal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.securite.Jetons;
import sn.sentinelle.securite.Role;

/** L5.5 : journal d'audit de l'outil chaîné, écrit par l'intercepteur, vérifiable. */
class JournalAuditTest extends IntegrationTest {

  @Autowired private JournalAuditService journal;
  @Autowired private EtablissementService etablissements;
  @Autowired private JdbcTemplate jdbc;

  private String etab;

  @BeforeEach
  void preparer() {
    etab = "jrnl-" + UUID.randomUUID().toString().substring(0, 8);
    etablissements.creer(etab, "Journal", null, null);
  }

  private RequestPostProcessor en(Role role) {
    return Jetons.jeton(role.name().toLowerCase() + ".jrnl", List.of(role), List.of(etab), null);
  }

  private Map<String, Object> derniere() {
    return jdbc.queryForMap("SELECT * FROM journal_audit_outil ORDER BY id DESC LIMIT 1");
  }

  @Test
  @DisplayName("Lecture, écriture et refus journalisés avec utilisateur, établissement et résultat")
  void ecrituresDeLIntercepteur() throws Exception {
    mvc.perform(get("/api/v1/etablissements/{e}/alertes", etab).with(en(Role.DPO)))
        .andExpect(status().isOk());
    assertThat(derniere())
        .containsEntry("utilisateur", "dpo.jrnl")
        .containsEntry("etablissement_code", etab)
        .containsEntry("action", "LISTE_ALERTES")
        .containsEntry("resultat", "SUCCES")
        .containsEntry("ressource", "/api/v1/etablissements/" + etab + "/alertes");

    mvc.perform(
            put("/api/v1/etablissements/{e}/regles/A06", etab)
                .with(en(Role.ADMIN_ETABLISSEMENT))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"parametres\":{\"seuil\":7}}"))
        .andExpect(status().isOk());
    assertThat(derniere())
        .containsEntry("action", "PARAMETRE_MODIFIE")
        .containsEntry("resultat", "SUCCES");

    // Refus de la chaîne de sécurité (rôle) : écrit par ReponsesSecurite.
    mvc.perform(
            put("/api/v1/etablissements/{e}/regles/A06", etab)
                .with(en(Role.DPO))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden());
    assertThat(derniere())
        .containsEntry("utilisateur", "dpo.jrnl")
        .containsEntry("action", "PARAMETRE_MODIFIE")
        .containsEntry("resultat", "REFUS");

    // Refus pour un autre établissement, sur une route non journalisée en cas de succès.
    mvc.perform(get("/api/v1/etablissements/autre-etab/lots").with(en(Role.ADMIN_ETABLISSEMENT)))
        .andExpect(status().isForbidden());
    assertThat(derniere())
        .containsEntry("etablissement_code", "autre-etab")
        .containsEntry("action", "ACCES")
        .containsEntry("resultat", "REFUS");

    // Lecture d'une alerte invisible : ERREUR (404), avec le motif de la route.
    mvc.perform(get("/api/v1/alertes/{id}", UUID.randomUUID()).with(en(Role.DPO)))
        .andExpect(status().isNotFound());
    assertThat(derniere())
        .containsEntry("action", "LECTURE_ALERTE")
        .containsEntry("resultat", "ERREUR");

    // Lecture non journalisée (historique des lots).
    long avant = jdbc.queryForObject("SELECT count(*) FROM journal_audit_outil", Long.class);
    mvc.perform(get("/api/v1/etablissements/{e}/lots", etab).with(en(Role.ADMIN_ETABLISSEMENT)))
        .andExpect(status().isOk());
    assertThat(jdbc.queryForObject("SELECT count(*) FROM journal_audit_outil", Long.class))
        .isEqualTo(avant);
  }

  @Test
  @DisplayName("Consultation du journal limitée aux établissements du jeton")
  void consultation() throws Exception {
    journal.ecrire("x", etab, "TEST", "/r", "127.0.0.1", ResultatJournal.SUCCES);
    journal.ecrire("x", "autre-" + etab, "TEST", "/r", "127.0.0.1", ResultatJournal.SUCCES);

    JsonNode page =
        lire(
            mvc.perform(get("/api/v1/journal-audit").with(en(Role.AUDITEUR)))
                .andExpect(status().isOk())
                .andReturn());
    assertThat(page.get("total").asInt()).isPositive();
    page.get("contenu").forEach(e -> assertThat(e.get("etablissement").asText()).isEqualTo(etab));
    mvc.perform(get("/api/v1/journal-audit").param("etab", "autre-" + etab).with(en(Role.AUDITEUR)))
        .andExpect(status().isForbidden());
    mvc.perform(
            get("/api/v1/journal-audit")
                .param("etab", etab)
                .param("utilisateur", "x")
                .with(en(Role.ADMIN_ETABLISSEMENT)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(1))
        .andExpect(jsonPath("$.contenu[0].action").value("TEST"));
  }

  @Test
  @DisplayName("Écritures concurrentes : la chaîne reste intègre")
  void concurrence() throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(8);
    try {
      List<Future<?>> taches = new ArrayList<>();
      for (int i = 0; i < 64; i++) {
        int n = i;
        taches.add(
            pool.submit(
                () ->
                    journal.ecrire(
                        "u" + n, etab, "TEST", "/r/" + n, null, ResultatJournal.SUCCES)));
      }
      for (Future<?> t : taches) {
        t.get();
      }
    } finally {
      pool.shutdown();
    }
    JournalAuditService.Verification v = diagnostic();
    assertThat(v.integre()).as("rupture à %s", v.premiereRupture()).isTrue();
    assertThat(v.entreesVerifiees()).isGreaterThanOrEqualTo(64);
  }

  @Test
  @DisplayName(
      "Ligne modifiée en base (trigger contourné par un superutilisateur) : rupture signalée")
  void ruptureDetectee() throws Exception {
    EntreeJournal cible =
        journal.ecrire(
            "dpo.jrnl",
            etab,
            "LECTURE_ALERTE",
            "/api/v1/alertes/1",
            "10.0.0.1",
            ResultatJournal.SUCCES);
    journal.ecrire("dpo.jrnl", etab, "EXPORT", "/api/v1/x", "10.0.0.1", ResultatJournal.SUCCES);
    assertThat(diagnostic().integre()).isTrue();
    mvc.perform(get("/api/v1/journal-audit/verification").with(en(Role.AUDITEUR)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.integre").value(true));

    // Le trigger refuse la modification au compte ordinaire…
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE journal_audit_outil SET utilisateur = 'personne' WHERE id = ?",
                    cible.id()))
        .rootCause()
        .hasMessageContaining("ajout seul");
    // … mais un superutilisateur peut désactiver les triggers de sa session.
    try {
      jdbc.execute(
          (org.springframework.jdbc.core.ConnectionCallback<Void>)
              c -> {
                try (var st = c.createStatement()) {
                  st.execute("SET session_replication_role = replica");
                  st.executeUpdate(
                      "UPDATE journal_audit_outil SET utilisateur = 'personne' WHERE id = "
                          + cible.id());
                  st.execute("SET session_replication_role = DEFAULT");
                }
                return null;
              });

      mvc.perform(get("/api/v1/journal-audit/verification").with(en(Role.AUDITEUR)))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.integre").value(false))
          .andExpect(jsonPath("$.premiereRupture").value(cible.id()));
    } finally {
      // Remise en état, pour les autres classes de test qui partagent la base.
      jdbc.execute(
          (org.springframework.jdbc.core.ConnectionCallback<Void>)
              c -> {
                try (var st = c.createStatement()) {
                  st.execute("SET session_replication_role = replica");
                  st.executeUpdate(
                      "UPDATE journal_audit_outil SET utilisateur = 'dpo.jrnl' WHERE id = "
                          + cible.id());
                  st.execute("SET session_replication_role = DEFAULT");
                }
                return null;
              });
    }
    assertThat(journal.verifier().integre()).isTrue();
  }

  /** Vérifie la chaîne et, en cas de rupture, affiche les lignes voisines (aide au diagnostic). */
  private JournalAuditService.Verification diagnostic() {
    JournalAuditService.Verification v = journal.verifier();
    if (!v.integre()) {
      jdbc.queryForList(
              "SELECT * FROM journal_audit_outil WHERE id BETWEEN ? AND ? ORDER BY id",
              v.premiereRupture() - 2,
              v.premiereRupture() + 1)
          .forEach(r -> System.out.println("RUPTURE " + r));
    }
    return v;
  }

  @Test
  @DisplayName("Le hachage couvre chaque champ et le précédent")
  void hachageCanonique() {
    var t = java.time.Instant.parse("2026-12-01T00:00:00.123456Z");
    String h =
        JournalAuditService.hachage(
            JournalAuditService.GENESE, t, "u", "e", "A", "r", "ip", "SUCCES");
    assertThat(h).hasSize(64);
    assertThat(
            JournalAuditService.hachage(
                JournalAuditService.GENESE, t, "u", "e", "A", "r", "ip", "REFUS"))
        .isNotEqualTo(h);
    assertThat(
            JournalAuditService.hachage(
                JournalAuditService.GENESE, t, "u", "f", "A", "r", "ip", "SUCCES"))
        .isNotEqualTo(h);
    assertThat(JournalAuditService.hachage("1".repeat(64), t, "u", "e", "A", "r", "ip", "SUCCES"))
        .isNotEqualTo(h);
    assertThat(
            JournalAuditService.hachage(
                JournalAuditService.GENESE, t.plusNanos(1000), "u", "e", "A", "r", "ip", "SUCCES"))
        .isNotEqualTo(h);
  }
}
