package sn.sentinelle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base des tests d'intégration : un seul conteneur PostgreSQL 16 et un seul contexte Spring pour
 * toutes les classes. L'horloge est fixée au 1er décembre 2026 à minuit UTC, date de référence des
 * jeux dorés ({@code docs/05} §5). Chaque classe utilise ses propres codes d'établissement.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(IntegrationTest.HorlogeFixe.class)
public abstract class IntegrationTest {

  public static final Instant DATE_REFERENCE = Instant.parse("2026-12-01T00:00:00Z");

  @ServiceConnection
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  static {
    POSTGRES.start();
  }

  @Autowired protected MockMvc mvc;
  @Autowired protected ObjectMapper json;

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
