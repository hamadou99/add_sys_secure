package sn.sentinelle.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import sn.sentinelle.semantique.ActifsSemantiques;
import sn.sentinelle.semantique.MagasinFaits;
import sn.sentinelle.semantique.MoteurConsultation;
import sn.sentinelle.semantique.MoteurDetection;
import sn.sentinelle.semantique.MoteurRegles;
import sn.sentinelle.semantique.ValidateurQualite;

/** Beans du moteur sémantique (module {@code sentinelle-semantique}, sans Spring). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SentinelleProperties.class)
public class SemantiqueConfiguration {

  /** Actifs {@code ontology/} chargés depuis le classpath ; échec au démarrage s'ils sont faux. */
  @Bean
  ActifsSemantiques actifsSemantiques() {
    return ActifsSemantiques.charger();
  }

  /** Magasin TDB2 sur disque, ou en mémoire si aucun répertoire n'est configuré. */
  @Bean(destroyMethod = "close")
  MagasinFaits magasinFaits(SentinelleProperties proprietes) throws java.io.IOException {
    Path repertoire = proprietes.tdb2();
    if (repertoire == null || repertoire.toString().isBlank()) {
      return MagasinFaits.enMemoire();
    }
    Files.createDirectories(repertoire);
    return MagasinFaits.ouvrir(repertoire);
  }

  @Bean
  MoteurRegles moteurRegles(ActifsSemantiques actifs) {
    return new MoteurRegles(actifs);
  }

  @Bean
  MoteurDetection moteurDetection() {
    return new MoteurDetection();
  }

  @Bean
  MoteurConsultation moteurConsultation() {
    return new MoteurConsultation();
  }

  @Bean
  ValidateurQualite validateurQualite(ActifsSemantiques actifs) {
    return new ValidateurQualite(actifs);
  }

  /** Horloge UTC, remplaçable dans les tests (jeux dorés à date fixe). */
  @Bean
  Clock horloge() {
    return Clock.systemUTC();
  }
}
