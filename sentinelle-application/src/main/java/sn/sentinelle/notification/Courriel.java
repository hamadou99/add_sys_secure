package sn.sentinelle.notification;

/**
 * Courriel prêt à partir. Le contenu ne porte ni pseudonyme de patient, ni catégorie de données, ni
 * nom de personne : seulement de quoi retrouver l'alerte dans Sentinelle (docs/07 §1).
 *
 * @param texte version texte brut
 * @param html version HTML (même contenu)
 */
public record Courriel(String sujet, String texte, String html) {}
