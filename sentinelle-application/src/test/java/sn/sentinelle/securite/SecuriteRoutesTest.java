package sn.sentinelle.securite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static sn.sentinelle.securite.Role.ADMIN_ETABLISSEMENT;
import static sn.sentinelle.securite.Role.ADMIN_PLATEFORME;
import static sn.sentinelle.securite.Role.AUDITEUR;
import static sn.sentinelle.securite.Role.DPO;
import static sn.sentinelle.securite.Role.PROFESSIONNEL;
import static sn.sentinelle.securite.Role.RSSI;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.yaml.snakeyaml.Yaml;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.etablissement.EtablissementService;

/**
 * L5.6 : chaque route de {@code api/openapi.yaml} renvoie {@code 401} sans jeton, {@code 403} avec
 * un rôle non admis ou pour un autre établissement, et passe la sécurité avec un rôle admis. Les
 * rôles attendus sont recopiés de {@code docs/07} §2, indépendamment de {@link MatriceAcces}.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SecuriteRoutesTest extends IntegrationTest {

  private static final String ETAB = "secu";
  private static final Set<Role> LECTEURS_ALERTES =
      EnumSet.of(ADMIN_ETABLISSEMENT, AUDITEUR, DPO, RSSI);

  /** Rôles admis par route, d'après docs/07 §2 (clé : « MÉTHODE chemin du contrat »). */
  private static final Map<String, Set<Role>> ATTENDU =
      Map.ofEntries(
          Map.entry("GET /etablissements", EnumSet.allOf(Role.class)),
          Map.entry("POST /etablissements", EnumSet.of(ADMIN_PLATEFORME)),
          Map.entry("GET /etablissements/{etab}/lots", EnumSet.of(ADMIN_ETABLISSEMENT, AUDITEUR)),
          Map.entry("POST /etablissements/{etab}/lots", EnumSet.of(ADMIN_ETABLISSEMENT)),
          Map.entry(
              "GET /etablissements/{etab}/lots/{lotId}", EnumSet.of(ADMIN_ETABLISSEMENT, AUDITEUR)),
          Map.entry(
              "GET /etablissements/{etab}/executions", EnumSet.of(ADMIN_ETABLISSEMENT, AUDITEUR)),
          Map.entry("POST /etablissements/{etab}/executions", EnumSet.of(ADMIN_ETABLISSEMENT)),
          Map.entry(
              "GET /etablissements/{etab}/executions/{executionId}",
              EnumSet.of(ADMIN_ETABLISSEMENT, AUDITEUR)),
          Map.entry("GET /etablissements/{etab}/regles", LECTEURS_ALERTES),
          Map.entry("PUT /etablissements/{etab}/regles/{code}", EnumSet.of(ADMIN_ETABLISSEMENT)),
          Map.entry("GET /etablissements/{etab}/alertes", LECTEURS_ALERTES),
          Map.entry("GET /etablissements/{etab}/alertes/export", LECTEURS_ALERTES),
          Map.entry("GET /alertes/{alerteId}", LECTEURS_ALERTES),
          Map.entry("POST /alertes/{alerteId}/transitions", EnumSet.of(DPO, RSSI)),
          Map.entry("GET /moi/alertes", EnumSet.of(PROFESSIONNEL)),
          Map.entry("POST /moi/alertes/{alerteId}/justification", EnumSet.of(PROFESSIONNEL)),
          Map.entry("GET /etablissements/{etab}/tableau-de-bord", LECTEURS_ALERTES),
          Map.entry(
              "GET /etablissements/{etab}/consultations/equipe-soin", EnumSet.of(DPO, AUDITEUR)),
          Map.entry(
              "GET /etablissements/{etab}/consultations/politiques",
              EnumSet.of(DPO, RSSI, AUDITEUR)),
          Map.entry(
              "GET /etablissements/{etab}/consultations/acces-refuses",
              EnumSet.of(DPO, RSSI, AUDITEUR)),
          Map.entry(
              "GET /etablissements/{etab}/consultations/statistiques",
              EnumSet.of(DPO, RSSI, AUDITEUR)),
          Map.entry(
              "GET /etablissements/{etab}/consultations/piste-audit", EnumSet.of(DPO, AUDITEUR)),
          Map.entry(
              "GET /etablissements/{etab}/rapport-conformite", EnumSet.of(DPO, RSSI, AUDITEUR)),
          Map.entry("POST /etablissements/{etab}/purges", EnumSet.of(ADMIN_ETABLISSEMENT)),
          Map.entry("GET /journal-audit", EnumSet.of(ADMIN_ETABLISSEMENT, AUDITEUR)),
          Map.entry(
              "GET /journal-audit/verification",
              EnumSet.of(ADMIN_PLATEFORME, ADMIN_ETABLISSEMENT, AUDITEUR)));

  @Autowired private EtablissementService etablissements;

  record Route(HttpMethod methode, String chemin) {
    String cle() {
      return methode.name() + " " + chemin;
    }

    boolean parEtablissement() {
      return chemin.contains("{etab}");
    }

    String url(String etab) {
      return "/api/v1"
          + chemin
              .replace("{etab}", etab)
              .replace("{code}", "A01")
              .replaceAll("\\{[a-zA-Z]+Id\\}", UUID.randomUUID().toString());
    }

    @Override
    public String toString() {
      return cle();
    }
  }

  @BeforeAll
  void creerEtablissement() {
    if (etablissements.lister().stream().noneMatch(e -> e.getCode().equals(ETAB))) {
      etablissements.creer(ETAB, "Sécurité", null, null);
    }
  }

  /** Toutes les opérations du contrat. */
  @SuppressWarnings("unchecked")
  static List<Route> routes() {
    try (InputStream in = Files.newInputStream(Path.of("..", "api", "openapi.yaml"))) {
      Map<String, Object> contrat = new Yaml().load(in);
      Map<String, Map<String, Object>> chemins =
          (Map<String, Map<String, Object>>) contrat.get("paths");
      List<Route> routes = new ArrayList<>();
      chemins.forEach(
          (chemin, operations) ->
              operations.keySet().stream()
                  .filter(m -> Set.of("get", "post", "put", "patch", "delete").contains(m))
                  .forEach(
                      m -> routes.add(new Route(HttpMethod.valueOf(m.toUpperCase()), chemin))));
      return routes;
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  static Stream<Arguments> routesEtRoles() {
    List<Arguments> cas = new ArrayList<>();
    for (Route r : routes()) {
      for (Role role : Role.values()) {
        cas.add(Arguments.of(r, role));
      }
    }
    return cas.stream();
  }

  private MvcResult appeler(Route r, String etab, RequestPostProcessor jeton) throws Exception {
    MockHttpServletRequestBuilder req = request(r.methode(), r.url(etab));
    if (r.methode() != HttpMethod.GET) {
      req.contentType(MediaType.APPLICATION_JSON).content("{}");
    }
    if (jeton != null) {
      req.with(jeton);
    }
    return mvc.perform(req).andReturn();
  }

  @Test
  @DisplayName("La table des attendus et MatriceAcces couvrent exactement les routes du contrat")
  void couverture() {
    Set<String> contrat = new TreeSet<>(routes().stream().map(Route::cle).toList());
    assertThat(new TreeSet<>(ATTENDU.keySet())).isEqualTo(contrat);
    Set<String> matrice = new TreeSet<>();
    MatriceAcces.REGLES.forEach(
        r -> matrice.add(r.methode().name() + " " + r.motif().substring("/api/v1".length())));
    assertThat(matrice).isEqualTo(contrat);
    ATTENDU.forEach(
        (cle, roles) -> {
          String[] p = cle.split(" ", 2);
          assertThat(EnumSet.copyOf(MatriceAcces.roles(HttpMethod.valueOf(p[0]), "/api/v1" + p[1])))
              .as(cle)
              .isEqualTo(roles);
        });
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("routes")
  @DisplayName("Sans jeton : 401 en problem+json avec WWW-Authenticate")
  void sansJeton(Route r) throws Exception {
    MvcResult res = appeler(r, ETAB, null);
    assertThat(res.getResponse().getStatus()).isEqualTo(401);
    assertThat(res.getResponse().getContentType()).startsWith("application/problem+json");
    assertThat(res.getResponse().getHeader("WWW-Authenticate")).startsWith("Bearer");
  }

  @ParameterizedTest(name = "{0} en {1}")
  @MethodSource("routesEtRoles")
  @DisplayName("Rôle non admis : 403 ; rôle admis : passe la sécurité ; autre établissement : 403")
  void parRole(Route r, Role role) throws Exception {
    MvcResult res = appeler(r, ETAB, Jetons.jeton(role, ETAB));
    int statut = res.getResponse().getStatus();
    if (ATTENDU.get(r.cle()).contains(role)) {
      assertThat(statut).as("%s en %s", r, role).isNotIn(401, 403);
      if (r.parEtablissement()) {
        assertThat(appeler(r, "autre-etab", Jetons.jeton(role, ETAB)).getResponse().getStatus())
            .as("%s, établissement absent du jeton", r)
            .isEqualTo(403);
        // Même un établissement inexistant donne 403 (pas 404) : rien n'est révélé.
        assertThat(appeler(r, ETAB, Jetons.jeton(role, "autre-etab")).getResponse().getStatus())
            .isEqualTo(403);
      }
    } else {
      assertThat(statut).as("%s en %s", r, role).isEqualTo(403);
      assertThat(res.getResponse().getContentType()).startsWith("application/problem+json");
    }
  }

  @Test
  @DisplayName("Jeton valide sans aucun rôle de Sentinelle : 403 partout")
  void sansRole() throws Exception {
    RequestPostProcessor nu = Jetons.jeton("nu", List.of(), List.of(ETAB), null);
    for (Route r : routes()) {
      int statut = appeler(r, ETAB, nu).getResponse().getStatus();
      assertThat(statut).as(r.cle()).isEqualTo(403);
    }
  }

  @Test
  @DisplayName("Santé publique (ENF-03), route inconnue refusée")
  void horsContrat() throws Exception {
    assertThat(
            mvc.perform(request(HttpMethod.GET, "/actuator/health"))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(200);
    assertThat(
            mvc.perform(
                    request(HttpMethod.GET, "/actuator/info").with(Jetons.jeton(AUDITEUR, ETAB)))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(403);
    assertThat(
            mvc.perform(request(HttpMethod.GET, "/api/v1/inconnue"))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(401);
  }

  @Test
  @DisplayName("Liste des établissements : ceux du jeton, tous pour l'administrateur de plateforme")
  void listeEtablissements() throws Exception {
    JsonNode dpo =
        lire(
            mvc.perform(
                    request(HttpMethod.GET, "/api/v1/etablissements").with(Jetons.jeton(DPO, ETAB)))
                .andReturn());
    assertThat(dpo.findValuesAsText("code")).containsExactly(ETAB);
    JsonNode admin =
        lire(
            mvc.perform(
                    request(HttpMethod.GET, "/api/v1/etablissements")
                        .with(Jetons.jeton(ADMIN_PLATEFORME, "aucun")))
                .andReturn());
    assertThat(admin.findValuesAsText("code")).contains(ETAB);
  }
}
