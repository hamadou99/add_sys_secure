package sn.sentinelle.config;

import java.nio.file.Path;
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
 */
@ConfigurationProperties(prefix = "sentinelle")
public record SentinelleProperties(
    String cleMaitre,
    String iriBase,
    Path tdb2,
    Path lots,
    Ingestion ingestion,
    Detection detection) {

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
}
