package sn.sentinelle;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.HealthComponent;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** L0.5 : l'application démarre, se connecte à PostgreSQL et {@code /actuator/health} est UP. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class SentinelleApplicationTest {

  @Container @ServiceConnection
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  @Autowired private TestRestTemplate http;

  @Autowired private HealthEndpoint sante;

  @Test
  void laSanteEstUpSurActuator() {
    ResponseEntity<String> reponse = http.getForEntity("/actuator/health", String.class);

    assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(reponse.getBody()).contains("\"status\":\"UP\"");
  }

  @Test
  void laBaseDeDonneesPostgresqlEstJointe() {
    HealthComponent baseDeDonnees = sante.healthForPath("db");

    assertThat(baseDeDonnees).isNotNull();
    assertThat(baseDeDonnees.getStatus()).isEqualTo(Status.UP);
  }
}
