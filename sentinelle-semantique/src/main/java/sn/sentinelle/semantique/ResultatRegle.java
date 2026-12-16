package sn.sentinelle.semantique;

import java.time.Duration;

/**
 * Bilan de l'application d'un fichier de règles.
 *
 * @param fichier nom du fichier {@code .ru}
 * @param duree durée d'exécution
 * @param triplesAjoutes nombre de triplets ajoutés au modèle par ce fichier
 */
public record ResultatRegle(String fichier, Duration duree, long triplesAjoutes) {}
