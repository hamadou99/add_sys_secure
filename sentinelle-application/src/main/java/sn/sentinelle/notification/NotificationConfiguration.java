package sn.sentinelle.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.securite.Role;

/** Annuaire des destinataires : Keycloak s'il est configuré, sinon un annuaire vide. */
@Configuration(proxyBeanMethods = false)
public class NotificationConfiguration {

  private static final Logger LOG = LoggerFactory.getLogger(NotificationConfiguration.class);

  @Bean
  @ConditionalOnMissingBean
  Annuaire annuaire(SentinelleProperties proprietes, ObjectMapper json) {
    if (proprietes.annuaire().configure()) {
      return new AnnuaireKeycloak(proprietes.annuaire(), json);
    }
    LOG.info(
        "No Keycloak directory configured (sentinelle.annuaire.url): e-mail recipients unknown");
    return new Annuaire() {
      @Override
      public List<String> personne(String etablissement, String personneId) {
        return List.of();
      }

      @Override
      public List<String> utilisateur(String etablissement, String nomUtilisateur) {
        return List.of();
      }

      @Override
      public List<String> role(String etablissement, Role role) {
        return List.of();
      }
    };
  }
}
