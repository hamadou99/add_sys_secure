package sn.sentinelle;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import sn.sentinelle.securite.Jetons;
import sn.sentinelle.securite.WithMockJwt;

/**
 * Base des tests d'intégration. Les requêtes passent par la vraie chaîne de sécurité : une classe
 * déclare l'identité de ses requêtes par {@link WithMockJwt} (sinon elles sont anonymes).
 *
 * <p>: un seul conteneur PostgreSQL 16 et un seul contexte Spring pour toutes les classes.
 * L'horloge est fixée au 1er décembre 2026 à minuit UTC, date de référence des jeux dorés ({@code
 * docs/05} §5). Chaque classe utilise ses propres codes d'établissement.
 */
@SpringBootTest
@Import(IntegrationTest.HorlogeFixe.class)
public abstract class IntegrationTest {

  public static final Instant DATE_REFERENCE = Instant.parse("2026-12-01T00:00:00Z");

  @ServiceConnection
  protected static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16-alpine");

  static {
    POSTGRES.start();
  }

  /** Requêtes de la classe, authentifiées par défaut selon son {@link WithMockJwt}. */
  protected MockMvc mvc;

  @Autowired protected ObjectMapper json;

  /**
   * Construit {@link #mvc} avec la chaîne de sécurité complète. Fait à l'injection, donc avant un
   * éventuel {@code @BeforeAll} d'une classe {@code PER_CLASS}.
   */
  @Autowired
  void construireMvc(WebApplicationContext contexte) {
    DefaultMockMvcBuilder constructeur =
        MockMvcBuilders.webAppContextSetup(contexte).apply(springSecurity());
    WithMockJwt identite =
        AnnotatedElementUtils.findMergedAnnotation(getClass(), WithMockJwt.class);
    if (identite != null) {
      constructeur.defaultRequest(get("/").with(Jetons.de(identite)));
    }
    mvc = constructeur.build();
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class HorlogeFixe {
    @Bean
    @Primary
    Clock horlogeFixe() {
      return Clock.fixed(DATE_REFERENCE, ZoneOffset.UTC);
    }
  }

  protected JsonNode lire(MvcResult resultat) throws Exception {
    return json.readTree(resultat.getResponse().getContentAsByteArray());
  }

  /** Attend qu'une valeur vérifie une condition (traitements asynchrones), 60 s au plus. */
  protected static <T> T attendre(Supplier<T> valeur, Predicate<T> condition) {
    Instant limite = Instant.now().plus(Duration.ofSeconds(60));
    T v = valeur.get();
    while (!condition.test(v)) {
      if (Instant.now().isAfter(limite)) {
        throw new AssertionError("Délai dépassé ; dernière valeur : " + v);
      }
      try {
        Thread.sleep(100);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new AssertionError(e);
      }
      v = valeur.get();
    }
    return v;
  }
}
