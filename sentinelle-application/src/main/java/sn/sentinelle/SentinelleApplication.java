package sn.sentinelle;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Point d'entrée de l'application Sentinelle (monolithe modulaire, ADR-005). */
@SpringBootApplication
public class SentinelleApplication {

  public static void main(String[] args) {
    SpringApplication.run(SentinelleApplication.class, args);
  }
}
