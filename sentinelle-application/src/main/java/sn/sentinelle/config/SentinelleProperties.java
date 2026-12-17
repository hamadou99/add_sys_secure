package sn.sentinelle.config;

import java.nio.file.Path;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Paramètres de l'application ({@code sentinelle.*}), alimentés par les variables d'environnement
 * de {@code deploy/docker-compose.yml}. Aucun secret n'a de valeur par défaut.
 *
 * @param cleMaitre clé maître AES-256 en base64 (32 octets) qui chiffre les clés de
 *     pseudonymisation des établissements ({@code SENTINELLE_CLE_MAITRE})
 * @param iriBase racine des IRI des faits ({@code SENTINELLE_IRI_BASE})
 * @param tdb2 répertoire TDB2 ; vide = magasin en mémoire (tests, démonstration)
 * @param lots répertoire où sont conservés les fichiers reçus
 * @param ingestion paramètres de l'ingestion
 * @param detection paramètres des exécutions de détection
 * @param revue paramètres du circuit de revue
 */
@ConfigurationProperties(prefix = "sentinelle")
public record SentinelleProperties(
    String cleMaitre,
    String iriBase,
    Path tdb2,
    Path lots,
    Ingestion ingestion,
    Detection detection,
    Revue revue) {

  public SentinelleProperties {
    revue = revue == null ? new Revue(Map.of()) : revue;
  }

  /**
   * @param seuilRejet taux de rejet toléré (0,05 = 5 %, EF-ING-03)
   * @param depot répertoire surveillé facultatif : {@code {depot}/{etab}/{fichier}}
   * @param intervalleDepotMs intervalle d'examen du répertoire surveillé
   */
  public record Ingestion(double seuilRejet, Path depot, long intervalleDepotMs) {}

  /**
   * @param cron planification des exécutions ({@code -} pour la désactiver)
   */
  public record Detection(String cron) {}

  /**
   * @param referents par code d'établissement, utilisateurs à qui sont affectées automatiquement
   *     les nouvelles alertes (EF-REV-06) : volet A au DPO, volet B au RSSI
   */
  public record Revue(Map<String, Referents> referents) {

    public Revue {
      referents = referents == null ? Map.of() : Map.copyOf(referents);
    }

    /** Référent d'un code de détection dans un établissement ; {@code null} si aucun. */
    public String referent(String codeEtablissement, String codeDetection) {
      Referents r = referents.get(codeEtablissement);
      if (r == null || codeDetection == null || codeDetection.isEmpty()) {
        return null;
      }
      String nom = codeDetection.charAt(0) == 'A' ? r.dpo() : r.rssi();
      return nom == null || nom.isBlank() ? null : nom.strip();
    }
  }

  /**
   * @param dpo nom d'utilisateur du DPO
   * @param rssi nom d'utilisateur du RSSI
   */
  public record Referents(String dpo, String rssi) {}
}
