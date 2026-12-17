package sn.sentinelle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.HealthComponent;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.health.Status;

/** L0.5 : l'application démarre, se connecte à PostgreSQL et {@code /actuator/health} est UP. */
class SentinelleApplicationTest extends IntegrationTest {

  @Autowired private HealthEndpoint sante;

  @Test
  void laSanteEstUpSurActuator() throws Exception {
    mvc.perform(get("/actuator/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"));
  }

  @Test
  void laBaseDeDonneesPostgresqlEstJointe() {
    HealthComponent baseDeDonnees = sante.healthForPath("db");

    assertThat(baseDeDonnees).isNotNull();
    assertThat(baseDeDonnees.getStatus()).isEqualTo(Status.UP);
  }
}
