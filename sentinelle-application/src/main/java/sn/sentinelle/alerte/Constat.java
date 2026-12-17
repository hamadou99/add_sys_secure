package sn.sentinelle.alerte;

import java.time.Instant;
import java.util.Map;

/**
 * Une ligne de résultat de détection, enrichie pour être lisible sans le graphe (L3.7) : nom et
 * service de la personne, identifiant source et type du sujet, preuve.
 */
public record Constat(
    TypeSujet sujetType,
    String sujetIdSource,
    String personneIri,
    String personneNom,
    String personneService,
    Instant horodatage,
    String details,
    Map<String, Object> preuve) {}
