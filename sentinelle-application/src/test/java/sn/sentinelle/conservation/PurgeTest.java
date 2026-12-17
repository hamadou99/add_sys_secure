package sn.sentinelle.conservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.alerte.Alerte;
import sn.sentinelle.alerte.AlerteRepository;
import sn.sentinelle.alerte.Constat;
import sn.sentinelle.alerte.EvenementAlerte;
import sn.sentinelle.alerte.EvenementAlerteRepository;
import sn.sentinelle.alerte.StatutAlerte;
import sn.sentinelle.alerte.TypeEvenement;
import sn.sentinelle.alerte.TypeSujet;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.detection.VerrouExecution;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.journal.EntreeJournal;
import sn.sentinelle.journal.JournalAuditService;
import sn.sentinelle.securite.Jetons;
import sn.sentinelle.securite.Role;
import sn.sentinelle.semantique.Gravite;
import sn.sentinelle.semantique.MagasinFaits;

/**
 * L7.4 : purge selon la durée de conservation (EF-ADM-04). L'horloge des tests est au 1er décembre
 * 2026 ; avec 12 mois de conservation, la limite est le 1er décembre 2025.
 */
class PurgeTest extends IntegrationTest {

  private static final String HAO = "https://example.org/healthaccessonto#";

  @Autowired private EtablissementService etablissements;
  @Autowired private MagasinFaits magasin;
  @Autowired private AlerteRepository alertes;
  @Autowired private EvenementAlerteRepository evenements;
  @Autowired private SentinelleProperties proprietes;
  @Autowired private JournalAuditService journal;
  @Autowired private VerrouExecution verrou;
  @Autowired private JdbcTemplate jdbc;

  @Test
  @DisplayName("purge faits, alertes clôturées et lots antérieurs à la limite, journalisée")
  void purgeAuDelaDeLaConservation() throws Exception {
    String etab = "purge-ok";
    UUID etabId = etablissements.creer(etab, "Purge", null, 12).getId();
    magasin.ajouter(etab, faits());

    // Alertes : seule la clôturée ancienne est purgée.
    UUID ancienneClose = alerte(etabId, "A01", "acces-ancien", "2025-06-01T00:00:00Z");
    cloturer(ancienneClose, "2025-06-10T00:00:00Z");
    UUID ancienneOuverte = alerte(etabId, "A02", "acces-ancien", "2025-06-01T00:00:00Z");
    UUID closeMaisRevueRecente = alerte(etabId, "A03", "acces-ancien", "2025-06-01T00:00:00Z");
    cloturer(closeMaisRevueRecente, "2026-01-15T00:00:00Z");
    UUID recente = alerte(etabId, "A01", "acces-recent", "2026-11-02T00:00:00Z");
    cloturer(recente, "2026-11-03T00:00:00Z");

    // Lots : l'ancien terminé est purgé avec son fichier ; l'ancien en cours et le récent restent.
    UUID lotAncien = lot(etabId, "2025-01-05T00:00:00Z", "IMPORTE");
    UUID lotEnCours = lot(etabId, "2025-01-06T00:00:00Z", "EN_COURS");
    UUID lotRecent = lot(etabId, "2026-11-05T00:00:00Z", "IMPORTE");
    Path fichierAncien = fichier(etab, lotAncien);
    Path fichierRecent = fichier(etab, lotRecent);

    mvc.perform(post("/api/v1/etablissements/" + etab + "/purges").with(admin(etab)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.limite").value("2025-12-01T00:00:00Z"))
        .andExpect(jsonPath("$.conservationMois").value(12))
        .andExpect(jsonPath("$.acces").value(1))
        .andExpect(jsonPath("$.sessions").value(1))
        .andExpect(jsonPath("$.relationsDeSoin").value(1))
        .andExpect(jsonPath("$.alertes").value(1))
        .andExpect(jsonPath("$.lots").value(1));

    Model restant = magasin.copier(etab);
    assertThat(restant.containsResource(restant.getResource("urn:t:acces-ancien"))).isFalse();
    assertThat(restant.containsResource(restant.getResource("urn:t:acces-recent"))).isTrue();
    assertThat(restant.containsResource(restant.getResource("urn:t:personne"))).isTrue();

    assertThat(alertes.findById(ancienneClose)).isEmpty();
    assertThat(count("SELECT count(*) FROM evenement_alerte WHERE alerte_id = ?", ancienneClose))
        .isZero();
    assertThat(alertes.findById(ancienneOuverte)).as("alerte encore en revue").isPresent();
    assertThat(alertes.findById(closeMaisRevueRecente)).isPresent();
    assertThat(alertes.findById(recente)).isPresent();

    assertThat(count("SELECT count(*) FROM lot_ingestion WHERE id = ?", lotAncien)).isZero();
    assertThat(count("SELECT count(*) FROM lot_ingestion WHERE id = ?", lotEnCours)).isOne();
    assertThat(count("SELECT count(*) FROM lot_ingestion WHERE id = ?", lotRecent)).isOne();
    assertThat(fichierAncien).doesNotExist();
    assertThat(fichierRecent).exists();

    List<EntreeJournal> entrees = journal.lister(Set.of(etab), null, null, 0, 20).contenu();
    assertThat(entrees)
        .anySatisfy(
            e -> {
              assertThat(e.action()).isEqualTo(PurgeService.ACTION);
              assertThat(e.utilisateur()).isEqualTo("admin.purge");
              assertThat(e.resultat()).isEqualTo("SUCCES");
              assertThat(e.ressource())
                  .contains("conservation 12 mois")
                  .contains("1 accès")
                  .contains("1 alerte(s)")
                  .contains("1 lot(s)")
                  .doesNotContain("HX-");
            })
        .anySatisfy(e -> assertThat(e.action()).isEqualTo("PURGE_DEMANDEE"));
    assertThat(journal.verifier().integre()).isTrue();

    // Une seconde purge ne trouve plus rien.
    mvc.perform(post("/api/v1/etablissements/" + etab + "/purges").with(admin(etab)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.acces").value(0))
        .andExpect(jsonPath("$.alertes").value(0))
        .andExpect(jsonPath("$.lots").value(0));
  }

  @Test
  @DisplayName("réservée à l'administrateur de l'établissement, refusée pendant une exécution")
  void droitsEtVerrou() throws Exception {
    String etab = "purge-verrou";
    etablissements.creer(etab, "Purge verrou", null, null);
    mvc.perform(
            post("/api/v1/etablissements/" + etab + "/purges")
                .with(Jetons.jeton("dpo.purge", List.of(Role.DPO), List.of(etab), null)))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/v1/etablissements/autre/purges").with(admin(etab)))
        .andExpect(status().isForbidden());
    try (VerrouExecution.Verrou pris = verrou.tenter(etab).orElseThrow()) {
      mvc.perform(post("/api/v1/etablissements/" + etab + "/purges").with(admin(etab)))
          .andExpect(status().isConflict());
    }
    mvc.perform(post("/api/v1/etablissements/" + etab + "/purges").with(admin(etab)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.conservationMois").value(24))
        .andExpect(jsonPath("$.limite").value("2024-12-01T00:00:00Z"));
  }

  private static Model faits() {
    String ttl =
        """
        @prefix hao: <%s> .
        @prefix prov: <http://www.w3.org/ns/prov#> .
        @prefix xsd: <http://www.w3.org/2001/XMLSchema#> .
        <urn:t:acces-ancien> a hao:DemandeAcces ; hao:demandeur <urn:t:personne> ;
          prov:startedAtTime "2025-06-01T08:00:00Z"^^xsd:dateTime .
        <urn:t:acces-recent> a hao:DemandeAcces ; hao:demandeur <urn:t:personne> ;
          prov:startedAtTime "2026-11-01T08:00:00Z"^^xsd:dateTime .
        <urn:t:session> a hao:SessionPrivilegiee ;
          prov:startedAtTime "2025-01-01T08:00:00Z"^^xsd:dateTime ;
          prov:endedAtTime "2025-01-01T09:00:00Z"^^xsd:dateTime .
        <urn:t:relation> a hao:RelationDeSoin ;
          prov:startedAtTime "2024-01-01T00:00:00Z"^^xsd:dateTime ;
          prov:endedAtTime "2025-03-01T00:00:00Z"^^xsd:dateTime .
        <urn:t:personne> a hao:Personne .
        """
            .formatted(HAO);
    Model m = ModelFactory.createDefaultModel();
    m.read(new StringReader(ttl), null, "TTL");
    return m;
  }

  private UUID alerte(UUID etabId, String code, String sujet, String detectee) {
    Instant quand = Instant.parse(detectee);
    Constat c =
        new Constat(
            TypeSujet.ACCES, sujet, null, null, null, quand, "Explication " + code, Map.of());
    UUID id =
        alertes
            .save(new Alerte(etabId, code, "urn:t:" + sujet, c, Gravite.ELEVEE, null, quand))
            .getId();
    evenements.save(
        new EvenementAlerte(
            id, TypeEvenement.CREATION, "planificateur", quand, null, null, StatutAlerte.NOUVELLE));
    return id;
  }

  private void cloturer(UUID alerte, String quand) {
    evenements.save(
        new EvenementAlerte(
            alerte,
            TypeEvenement.CLOTURE,
            "dpo.purge",
            Instant.parse(quand),
            "[LEGITIME]",
            StatutAlerte.EN_ANALYSE,
            StatutAlerte.CLOTUREE));
    jdbc.update("UPDATE alerte SET statut = 'CLOTUREE' WHERE id = ?", alerte);
  }

  private UUID lot(UUID etabId, String recu, String statut) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO lot_ingestion (id, etablissement_id, type_fichier, nom_fichier,"
            + " empreinte_sha256, statut, depose_par, recu_le) VALUES (?, ?, 'ACCES', 'acces.csv',"
            + " ?, ?, 'admin', ?)",
        id,
        etabId,
        UUID.randomUUID().toString().replace("-", "") + "0".repeat(32),
        statut,
        Timestamp.from(Instant.parse(recu)));
    return id;
  }

  private Path fichier(String etab, UUID lot) throws Exception {
    Path f = proprietes.lots().resolve(etab).resolve(lot.toString());
    Files.createDirectories(f.getParent());
    Files.writeString(f, "acces_id,horodatage\n");
    return f;
  }

  private long count(String sql, UUID id) {
    return jdbc.queryForObject(sql, Long.class, id);
  }

  private static RequestPostProcessor admin(String etab) {
    return Jetons.jeton("admin.purge", List.of(Role.ADMIN_ETABLISSEMENT), List.of(etab), null);
  }
}
