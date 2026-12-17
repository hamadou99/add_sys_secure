package sn.sentinelle.lot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.JeuEchantillon;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.ingestion.TypeFichier;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.WithMockJwt;
import sn.sentinelle.semantique.MagasinFaits;

/** L3.4 : dépôt, empreinte, refus des doublons, traitement asynchrone, rapport, statuts. */
@WithMockJwt(
    nom = "admin.lot",
    roles = {Role.ADMIN_PLATEFORME, Role.ADMIN_ETABLISSEMENT},
    etablissements = {
      "lot-ok",
      "lot-doublon",
      "lot-nom-patient",
      "lot-rejets",
      "lot-fhir",
      "lot-qualite",
      "lot-a",
      "lot-b",
      "lot-depot"
    })
class LotApiTest extends IntegrationTest {

  private static final String SERVICES =
      "service_id;libelle;rattache_a\nmedecine;Médecine;\ncardio;Cardiologie;medecine\n";

  @Autowired private MagasinFaits magasin;
  @Autowired private IngestionService ingestion;
  @Autowired private SentinelleProperties proprietes;
  private JeuEchantillon jeu;

  @BeforeEach
  void preparer() {
    jeu = new JeuEchantillon(mvc, json);
  }

  @Test
  @DisplayName("EF-ING-08 un dépôt est accepté (202), traité, historisé, et ses triplets stockés")
  void depotTraite() throws Exception {
    jeu.creerEtablissement("lot-ok");

    String id = jeu.deposer("lot-ok", "SERVICES", "services.csv", SERVICES);
    JsonNode lot = jeu.attendreLot("lot-ok", id);

    assertThat(lot.get("statut").asText()).isEqualTo("IMPORTE");
    assertThat(lot.get("type").asText()).isEqualTo("SERVICES");
    assertThat(lot.get("nomFichier").asText()).isEqualTo("services.csv");
    assertThat(lot.get("nbLignes").asInt()).isEqualTo(2);
    assertThat(lot.get("nbRejets").asInt()).isZero();
    assertThat(lot.get("nbTriplets").asInt()).isPositive();
    assertThat(lot.get("deposePar").asText()).isEqualTo("admin.lot");
    assertThat(lot.get("termineLe").asText()).isNotBlank();
    assertThat(lot.get("empreinteSha256").asText())
        .isEqualTo(
            HexFormat.of()
                .formatHex(
                    java.security.MessageDigest.getInstance("SHA-256")
                        .digest(SERVICES.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
    assertThat(magasin.taille("lot-ok")).isEqualTo(lot.get("nbTriplets").asLong());
    assertThat(proprietes.lots().resolve("lot-ok").resolve(id)).exists();

    mvc.perform(get("/api/v1/etablissements/lot-ok/lots"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(1))
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.contenu[0].id").value(id));
  }

  @Test
  @DisplayName("Un fichier identique déjà importé est refusé (409) ; un autre type passe")
  void doublonRefuse() throws Exception {
    jeu.creerEtablissement("lot-doublon");
    jeu.attendreLot("lot-doublon", jeu.deposer("lot-doublon", "SERVICES", "a.csv", SERVICES));

    mvc.perform(
            multipart("/api/v1/etablissements/lot-doublon/lots")
                .file(new MockMultipartFile("fichier", "b.csv", "text/csv", SERVICES.getBytes()))
                .param("type", "SERVICES"))
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

    // Même contenu, autre type : ce n'est pas un doublon (le lot est refusé pour ses en-têtes).
    JsonNode autre =
        jeu.attendreLot("lot-doublon", jeu.deposer("lot-doublon", "SYSTEMES", "c.csv", SERVICES));
    assertThat(autre.get("statut").asText()).isEqualTo("REFUSE");
  }

  @Test
  @DisplayName("EF-ING-07 un fichier avec une colonne de nom de patient est refusé, avec motif")
  void nomPatientRefuse() throws Exception {
    jeu.creerEtablissement("lot-nom-patient");
    String id =
        jeu.deposer(
            "lot-nom-patient",
            "PATIENTS",
            "patients.csv",
            "patient_pseudo;dossier_id;nom_patient\nHX-0001;DOS-1;Dupont\n");

    JsonNode lot = jeu.attendreLot("lot-nom-patient", id);

    assertThat(lot.get("statut").asText()).isEqualTo("REFUSE");
    assertThat(lot.get("rejets").get(0).get("ligne").asInt()).isZero();
    assertThat(lot.get("rejets").get(0).get("motif").asText()).contains("nom_patient");
    assertThat(magasin.taille("lot-nom-patient")).isZero();

    // Un fichier refusé peut être redéposé à l'identique : le lot est retraité.
    String encore =
        jeu.deposer(
            "lot-nom-patient",
            "PATIENTS",
            "patients.csv",
            "patient_pseudo;dossier_id;nom_patient\nHX-0001;DOS-1;Dupont\n");
    assertThat(encore).isEqualTo(id);
    assertThat(jeu.attendreLot("lot-nom-patient", id).get("statut").asText()).isEqualTo("REFUSE");
  }

  @Test
  @DisplayName(
      "EF-ING-03 des lignes rejetées sous le seuil : IMPORTE_AVEC_REJETS, motifs par ligne")
  void rejetsSousLeSeuil() throws Exception {
    jeu.creerEtablissement("lot-rejets");
    StringBuilder csv = new StringBuilder("service_id;libelle;rattache_a\n");
    for (int i = 0; i < 30; i++) {
      csv.append("s").append(i).append(";Service ").append(i).append(";\n");
    }
    csv.append("orphelin;Orphelin;inconnu\n");

    JsonNode lot =
        jeu.attendreLot(
            "lot-rejets", jeu.deposer("lot-rejets", "SERVICES", "services.csv", csv.toString()));

    assertThat(lot.get("statut").asText()).isEqualTo("IMPORTE_AVEC_REJETS");
    assertThat(lot.get("nbRejets").asInt()).isEqualTo(1);
    assertThat(lot.get("rejets").get(0).get("ligne").asInt()).isEqualTo(32);
    assertThat(lot.get("rejets").get(0).get("motif").asText()).contains("inconnu");
  }

  @Test
  @DisplayName("EF-ING-02 un Bundle FHIR AuditEvent est converti et importé comme des accès")
  void fhir() throws Exception {
    jeu.creerEtablissement("lot-fhir");
    for (TypeFichier type : TypeFichier.values()) {
      if (type == TypeFichier.ACCES) {
        continue;
      }
      jeu.attendreLot(
          "lot-fhir",
          jeu.deposer("lot-fhir", type.name(), type.chemin(), JeuEchantillon.fichier(type)));
    }
    byte[] bundle =
        Files.readAllBytes(Path.of("..", "data", "samples", "fhir", "auditevent-A-0006.json"));

    JsonNode lot =
        jeu.attendreLot(
            "lot-fhir", jeu.deposer("lot-fhir", "FHIR_AUDITEVENT", "audit.json", bundle));

    assertThat(lot.get("statut").asText()).isEqualTo("IMPORTE");
    assertThat(lot.get("type").asText()).isEqualTo("FHIR_AUDITEVENT");
    assertThat(lot.get("nbLignes").asInt()).isEqualTo(1);
    assertThat(lot.get("nbTriplets").asInt()).isPositive();
  }

  @Test
  @DisplayName("EF-ING-06 le rapport de qualité SHACL du lot est attaché au lot")
  void rapportQualite() throws Exception {
    jeu.creerEtablissement("lot-qualite");
    jeu.deposerTout("lot-qualite");
    // A-0001 existe déjà avec le compte C-001 : en mode ajout, l'accès aurait deux comptes.
    JsonNode lot =
        jeu.attendreLot(
            "lot-qualite",
            jeu.deposer(
                "lot-qualite",
                "ACCES",
                "acces-correction.csv",
                "acces_id;horodatage;personne_id;compte_id;patient_pseudo;categorie_id;action;"
                    + "contexte;decision;justification;poste\n"
                    + "A-0001;2026-11-03T09:12:00Z;P-MED-01;C-002;HX-0001;donnees_cliniques;read;"
                    + "NORMAL;ACCORDE;;PC-MI-04\n"));

    assertThat(lot.get("statut").asText()).isEqualTo("IMPORTE");
    assertThat(lot.get("rapportQualite")).hasSize(1);
    JsonNode violation = lot.get("rapportQualite").get(0);
    assertThat(violation.get("noeud").asText()).endsWith("/acces/A-0001");
    assertThat(violation.get("message").asText())
        .isEqualTo("Plusieurs comptes pour un même accès.");
    assertThat(violation.get("severite").asText()).isEqualTo("AVERTISSEMENT");
  }

  @Test
  @DisplayName("Lot d'un autre établissement ou inexistant : 404 ; type inconnu : 422")
  void introuvable() throws Exception {
    jeu.creerEtablissement("lot-a");
    jeu.creerEtablissement("lot-b");
    String id = jeu.deposer("lot-a", "SERVICES", "services.csv", SERVICES);

    mvc.perform(get("/api/v1/etablissements/lot-b/lots/{id}", id)).andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/etablissements/lot-a/lots/{id}", UUID.randomUUID()))
        .andExpect(status().isNotFound());
    mvc.perform(
            multipart("/api/v1/etablissements/lot-a/lots")
                .file(new MockMultipartFile("fichier", "x.csv", "text/csv", new byte[] {1}))
                .param("type", "INCONNU"))
        .andExpect(status().isUnprocessableEntity());
    jeu.attendreLot("lot-a", id);
  }

  @Test
  @DisplayName("EF-ING-01 répertoire surveillé : fichiers importés dans l'ordre, puis rangés")
  void repertoireSurveille(@org.junit.jupiter.api.io.TempDir Path depot) throws Exception {
    jeu.creerEtablissement("lot-depot");
    Path etab = Files.createDirectories(depot.resolve("lot-depot"));
    // Déposés « dans le désordre » : les catégories référencent les services.
    Files.write(etab.resolve("categories.csv"), JeuEchantillon.fichier(TypeFichier.CATEGORIES));
    Files.write(etab.resolve("services.csv"), JeuEchantillon.fichier(TypeFichier.SERVICES));
    Files.writeString(etab.resolve("notes.txt"), "rien");
    Files.createDirectories(depot.resolve("inconnu"));
    Files.writeString(depot.resolve("inconnu").resolve("services.csv"), SERVICES);
    SentinelleProperties avecDepot =
        new SentinelleProperties(
            proprietes.cleMaitre(),
            proprietes.iriBase(),
            proprietes.tdb2(),
            proprietes.lots(),
            new SentinelleProperties.Ingestion(0.05, depot, 1000),
            proprietes.detection(),
            proprietes.revue(),
            proprietes.notifications(),
            proprietes.annuaire(),
            proprietes.purge());

    new RepertoireSurveille(ingestion, avecDepot).examiner();

    assertThat(etab.resolve("traites").resolve("services.csv")).exists();
    assertThat(etab.resolve("traites").resolve("categories.csv")).exists();
    assertThat(etab.resolve("ignores").resolve("notes.txt")).exists();
    assertThat(depot.resolve("inconnu").resolve("ignores").resolve("services.csv")).exists();
    var lots = ingestion.lister("lot-depot", 0, 10).getContent();
    assertThat(lots).hasSize(2);
    for (LotIngestion lot : lots) {
      JsonNode fini = jeu.attendreLot("lot-depot", lot.getId().toString());
      assertThat(fini.get("statut").asText()).as(fini.toString()).isEqualTo("IMPORTE");
      assertThat(fini.get("deposePar").asText()).isEqualTo("repertoire-surveille");
    }
  }
}
