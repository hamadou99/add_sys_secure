package sn.sentinelle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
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
import sn.sentinelle.alerte.Alerte;
import sn.sentinelle.alerte.AlerteRepository;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.etablissement.EtablissementRepository;
import sn.sentinelle.ingestion.IriPivot;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.WithMockJwt;

/**
 * L3.9 : jeu doré « échantillon » à travers toute l'application. Établissement {@code demo}, dépôt
 * par l'API de tous les fichiers de {@code data/samples/pivot} dans l'ordre, exécution, alertes en
 * base = sujets attendus de l'oracle ({@code tools/verifier_reference.py}, {@code
 * JEUX["echantillon"]}, {@code seuil} = 5) ; une seconde exécution ne crée aucune alerte.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@WithMockJwt(
    roles = {Role.ADMIN_PLATEFORME, Role.ADMIN_ETABLISSEMENT, Role.AUDITEUR},
    etablissements = {"demo"})
class ApplicationGoldenTest extends IntegrationTest {

  static final String ETAB = "demo";

  /** Copie exacte de {@code JEUX["echantillon"]["attendu"]} dans l'oracle Python. */
  static final Map<String, Set<String>> ATTENDU =
      Map.ofEntries(
          Map.entry("A01", Set.of("acces/A-0005", "acces/A-0008", "acces/A-0011")),
          Map.entry("A02", Set.of("acces/A-0007")),
          Map.entry("A03", Set.of("acces/A-0006", "acces/A-0007")),
          Map.entry("A04", Set.of("acces/A-0009", "acces/A-0010")),
          Map.entry("A05", Set.of("acces/A-0011")),
          Map.entry("A06", Set.of("personne/P-INF-01")),
          Map.entry("A07", Set.of("acces/A-0008")),
          Map.entry("A08", Set.of("acces/A-0023")),
          Map.entry("B01", Set.of("compte/C-005")),
          Map.entry("B02", Set.of("compte/C-012", "compte/C-013")),
          Map.entry("B03", Set.of("personne/P-TEC-02")),
          Map.entry("B04", Set.of("session/S-003")),
          Map.entry("B05", Set.of("session/S-002")),
          Map.entry("B06", Set.of("session/S-002")),
          Map.entry("B07", Set.of("compte/C-009")));

  @Autowired private AlerteRepository alertes;
  @Autowired private EtablissementRepository etablissements;
  @Autowired private SentinelleProperties proprietes;

  private UUID etab;
  private String base;
  private JsonNode premiere;

  @BeforeAll
  void deposerEtExecuter() throws Exception {
    JeuEchantillon jeu = new JeuEchantillon(mvc, json);
    jeu.creerEtablissement(ETAB);
    etab = etablissements.findByCode(ETAB).orElseThrow().getId();
    base = IriPivot.pour(proprietes.iriBase(), ETAB).base();
    jeu.deposerTout(ETAB);
    mvc.perform(
            put("/api/v1/etablissements/demo/regles/A06")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"parametres\":{\"seuil\":5}}"))
        .andExpect(status().isOk());
    premiere = executer();
  }

  private JsonNode executer() throws Exception {
    String id =
        lire(mvc.perform(post("/api/v1/etablissements/demo/executions"))
                .andExpect(status().isAccepted())
                .andReturn())
            .get("id")
            .asText();
    return attendre(
        () -> {
          try {
            return lire(
                mvc.perform(get("/api/v1/etablissements/demo/executions/{id}", id)).andReturn());
          } catch (Exception e) {
            throw new IllegalStateException(e);
          }
        },
        e -> !e.get("statut").asText().equals("EN_COURS"));
  }

  private Map<String, Set<String>> alertesEnBase() {
    Map<String, Set<String>> parCode = new TreeMap<>();
    for (Alerte a : alertes.findByEtablissementId(etab)) {
      parCode
          .computeIfAbsent(a.getCode(), c -> new HashSet<>())
          .add(a.getSujetIri().replace(base, ""));
    }
    return parCode;
  }

  @Test
  @Order(1)
  @DisplayName("L3.9 les alertes en base sont exactement les sujets attendus de l'oracle")
  void alertesIdentiquesALOracle() {
    assertThat(premiere.get("statut").asText()).as(premiere.toString()).isEqualTo("TERMINEE");
    assertThat(alertesEnBase()).isEqualTo(new TreeMap<>(ATTENDU));
  }

  @Test
  @Order(1)
  @DisplayName("EF-REV-06 nouvelles alertes affectées au DPO (volet A) et au RSSI (volet B)")
  void affectationAutomatique() {
    assertThat(alertes.findByEtablissementId(etab))
        .isNotEmpty()
        .allSatisfy(
            a ->
                assertThat(a.getAssigneeA())
                    .as(a.getCode())
                    .isEqualTo(a.getCode().startsWith("A") ? "dpo.demo" : "rssi.demo"));
  }

  @Test
  @Order(2)
  @DisplayName("EF-DET-07 le rapport donne durées par étape, triplets, alertes nouvelles par code")
  void rapport() {
    JsonNode rapport = premiere.get("rapport");
    assertThat(rapport.get("triplets").asInt()).isPositive();
    assertThat(rapport.get("dureesMs").has("chargement")).isTrue();
    assertThat(rapport.get("dureesMs").has("regles/00-inference.ru")).isTrue();
    assertThat(rapport.get("dureesMs").has("detection/A01")).isTrue();
    for (Map.Entry<String, Set<String>> e : ATTENDU.entrySet()) {
      JsonNode compteur = rapport.get("alertesParCode").get(e.getKey());
      assertThat(compteur.get("nouvelles").asInt()).as(e.getKey()).isEqualTo(e.getValue().size());
      assertThat(compteur.get("existantes").asInt()).as(e.getKey()).isZero();
    }
  }

  @Test
  @Order(3)
  @DisplayName("L3.7 les alertes sont enrichies : personne, service, source, type, gravité")
  void enrichissement() throws Exception {
    mvc.perform(get("/api/v1/etablissements/demo/alertes").param("code", "A07"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(1))
        .andExpect(jsonPath("$.contenu[0].sujetType").value("ACCES"))
        .andExpect(jsonPath("$.contenu[0].sujetIdSource").value("A-0008"))
        .andExpect(jsonPath("$.contenu[0].gravite").value("CRITIQUE"))
        .andExpect(jsonPath("$.contenu[0].statut").value("NOUVELLE"))
        .andExpect(jsonPath("$.contenu[0].personneNom").isNotEmpty())
        .andExpect(jsonPath("$.contenu[0].personneService").isNotEmpty())
        .andExpect(jsonPath("$.contenu[0].libelle").isNotEmpty())
        .andExpect(jsonPath("$.contenu[0].autresCodesMemeSujet[0]").value("A01"));
    mvc.perform(get("/api/v1/etablissements/demo/alertes").param("code", "B05"))
        .andExpect(jsonPath("$.contenu[0].sujetType").value("SESSION"))
        .andExpect(jsonPath("$.contenu[0].sujetIdSource").value("S-002"))
        .andExpect(jsonPath("$.contenu[0].autresCodesMemeSujet[0]").value("B06"));
    mvc.perform(get("/api/v1/etablissements/demo/alertes").param("code", "A06"))
        .andExpect(jsonPath("$.contenu[0].sujetType").value("PERSONNE"))
        .andExpect(jsonPath("$.contenu[0].sujetIdSource").value("P-INF-01"))
        .andExpect(jsonPath("$.contenu[0].personneNom").isNotEmpty());
  }

  @Test
  @Order(4)
  @DisplayName("EF-REV-01 filtres, tri et pagination de la liste des alertes")
  void filtres() throws Exception {
    int total = ATTENDU.values().stream().mapToInt(Set::size).sum();
    mvc.perform(get("/api/v1/etablissements/demo/alertes"))
        .andExpect(jsonPath("$.total").value(total))
        .andExpect(jsonPath("$.contenu[0].gravite").value("CRITIQUE"));
    mvc.perform(get("/api/v1/etablissements/demo/alertes").param("volet", "B"))
        .andExpect(jsonPath("$.total").value(8));
    mvc.perform(get("/api/v1/etablissements/demo/alertes").param("code", "B04", "B05", "B06"))
        .andExpect(jsonPath("$.total").value(3));
    mvc.perform(get("/api/v1/etablissements/demo/alertes").param("gravite", "CRITIQUE"))
        .andExpect(jsonPath("$.total").value(2));
    mvc.perform(get("/api/v1/etablissements/demo/alertes").param("statut", "CLOTUREE"))
        .andExpect(jsonPath("$.total").value(0));
    mvc.perform(
            get("/api/v1/etablissements/demo/alertes")
                .param("depuis", "2026-11-01T00:00:00Z")
                .param("jusqua", "2026-12-01T00:00:00Z"))
        .andExpect(jsonPath("$.total").value(org.hamcrest.Matchers.lessThan(total)));
    mvc.perform(get("/api/v1/etablissements/demo/alertes").param("personne", "P-INF-01"))
        .andExpect(jsonPath("$.contenu[*].code").value(org.hamcrest.Matchers.hasItem("A06")));
    mvc.perform(
            get("/api/v1/etablissements/demo/alertes")
                .param("tri", "horodatage")
                .param("taille", "5")
                .param("page", "1"))
        .andExpect(jsonPath("$.total").value(total))
        .andExpect(jsonPath("$.page").value(1))
        .andExpect(jsonPath("$.contenu.length()").value(5));
    mvc.perform(get("/api/v1/etablissements/demo/alertes").param("taille", "500"))
        .andExpect(status().isUnprocessableEntity());
    mvc.perform(get("/api/v1/etablissements/demo/alertes").param("tri", "nom"))
        .andExpect(status().isUnprocessableEntity());

    // Le service filtré est celui de la personne d'une alerte connue.
    String service =
        alertes.findByEtablissementId(etab).stream()
            .filter(a -> a.getPersonneService() != null)
            .findFirst()
            .orElseThrow()
            .getPersonneService();
    long attendu =
        alertes.findByEtablissementId(etab).stream()
            .filter(a -> service.equals(a.getPersonneService()))
            .count();
    mvc.perform(get("/api/v1/etablissements/demo/alertes").param("service", service.toUpperCase()))
        .andExpect(jsonPath("$.total").value(attendu));
  }

  @Test
  @Order(5)
  @DisplayName("docs/05 §4 regroupement par sujet : une ligne par sujet, la plus grave")
  void regroupement() throws Exception {
    Set<String> sujets = new HashSet<>();
    ATTENDU.values().forEach(sujets::addAll);
    JsonNode page =
        lire(
            mvc.perform(
                    get("/api/v1/etablissements/demo/alertes")
                        .param("regrouperParSujet", "true")
                        .param("taille", "200"))
                .andExpect(status().isOk())
                .andReturn());
    assertThat(page.get("total").asInt()).isEqualTo(sujets.size());
    Map<String, JsonNode> parSource = new HashMap<>();
    page.get("contenu").forEach(a -> parSource.put(a.get("sujetIdSource").asText(), a));
    // A-0008 : A01 (ELEVEE) et A07 (CRITIQUE) → A07 représente le sujet.
    assertThat(parSource.get("A-0008").get("code").asText()).isEqualTo("A07");
    assertThat(parSource.get("A-0008").get("autresCodesMemeSujet").get(0).asText())
        .isEqualTo("A01");
    // A-0011 : A01 (ELEVEE) et A05 (CRITIQUE) → A05.
    assertThat(parSource.get("A-0011").get("code").asText()).isEqualTo("A05");
    // A-0007 : A02 et A03, même gravité → le plus petit code.
    assertThat(parSource.get("A-0007").get("code").asText()).isEqualTo("A02");
  }

  @Test
  @Order(6)
  @DisplayName("EF-REV-02 détail d'une alerte : preuve, historique, version ; 404 si inconnue")
  void detail() throws Exception {
    Alerte a07 =
        alertes.findByEtablissementId(etab).stream()
            .filter(a -> a.getCode().equals("A07"))
            .findFirst()
            .orElseThrow();
    mvc.perform(get("/api/v1/alertes/{id}", a07.getId()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("A07"))
        .andExpect(jsonPath("$.preuve.code").value("A07"))
        .andExpect(jsonPath("$.preuve.versionRequete").isNotEmpty())
        .andExpect(jsonPath("$.preuve.variables.sujet.valeur").value(a07.getSujetIri()))
        .andExpect(jsonPath("$.evenements[0].type").value("CREATION"))
        .andExpect(jsonPath("$.evenements[0].statutApres").value("NOUVELLE"))
        .andExpect(jsonPath("$.premiereDetectionLe").value("2026-12-01T00:00:00Z"))
        .andExpect(jsonPath("$.version").value(0))
        .andExpect(jsonPath("$.actionsPossibles").isArray());
    mvc.perform(get("/api/v1/alertes/{id}", UUID.randomUUID()))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
  }

  @Test
  @Order(7)
  @DisplayName("EF-REV-08 export CSV de la liste filtrée")
  void export() throws Exception {
    String csv =
        mvc.perform(get("/api/v1/etablissements/demo/alertes/export").param("volet", "B"))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("text/csv"))
            .andExpect(
                header()
                    .string(
                        "Content-Disposition",
                        org.hamcrest.Matchers.containsString("alertes-demo.csv")))
            .andReturn()
            .getResponse()
            .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    List<String> lignes = csv.lines().toList();
    assertThat(lignes.getFirst()).startsWith("id;code;libelle;gravite;statut;sujet_type");
    assertThat(lignes).hasSize(1 + 8);
    assertThat(lignes.subList(1, lignes.size())).allMatch(l -> l.split(";")[1].startsWith("B"));
  }

  @Test
  @Order(8)
  @DisplayName("L3.9 seconde exécution : aucune nouvelle alerte, les mêmes alertes sont retrouvées")
  void idempotence() throws Exception {
    long avant = alertes.count();

    JsonNode seconde = executer();

    assertThat(seconde.get("statut").asText()).isEqualTo("TERMINEE");
    assertThat(alertes.count()).isEqualTo(avant);
    assertThat(alertesEnBase()).isEqualTo(new TreeMap<>(ATTENDU));
    for (Map.Entry<String, Set<String>> e : ATTENDU.entrySet()) {
      JsonNode compteur = seconde.get("rapport").get("alertesParCode").get(e.getKey());
      assertThat(compteur.get("nouvelles").asInt()).as(e.getKey()).isZero();
      assertThat(compteur.get("existantes").asInt()).as(e.getKey()).isEqualTo(e.getValue().size());
    }
    assertThat(alertes.findByEtablissementId(etab))
        .allMatch(a -> a.getExecutionId().toString().equals(seconde.get("id").asText()));
  }
}
