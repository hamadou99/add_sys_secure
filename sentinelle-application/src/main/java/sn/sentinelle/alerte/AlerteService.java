package sn.sentinelle.alerte;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.jena.rdf.model.Model;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.sentinelle.detection.RapportExecution.CompteurAlertes;
import sn.sentinelle.semantique.DefinitionDetection;
import sn.sentinelle.semantique.Gravite;
import sn.sentinelle.semantique.ResultatDetection;

/** Création et mise à jour des alertes à partir des résultats d'une détection (L3.7). */
@Service
public class AlerteService {

  private final AlerteRepository alertes;
  private final EvenementAlerteRepository evenements;

  public AlerteService(AlerteRepository alertes, EvenementAlerteRepository evenements) {
    this.alertes = alertes;
    this.evenements = evenements;
  }

  /**
   * Rapproche les résultats d'une détection des alertes existantes (EF-DET-03), clé {@code
   * (établissement, code, sujet)} :
   *
   * <ul>
   *   <li>sujet inconnu : nouvelle alerte {@code NOUVELLE}, événement {@code CREATION} ;
   *   <li>alerte ouverte : {@code derniere_detection_le} et exécution mises à jour ;
   *   <li>alerte close : rouverte ({@code NOUVELLE}, événement {@code REDETECTION}) seulement si
   *       l'horodatage de l'événement est postérieur à la dernière clôture ; sinon inchangée.
   * </ul>
   *
   * Un sujet présent sur plusieurs lignes (A06 : une ligne par jour) donne une seule alerte, avec
   * la ligne la plus récente.
   */
  @Transactional
  public CompteurAlertes rapprocher(
      UUID etablissementId,
      DefinitionDetection detection,
      Gravite gravite,
      Map<String, Object> parametres,
      List<ResultatDetection> resultats,
      Model modele,
      UUID executionId,
      Instant maintenant) {
    Map<String, ResultatDetection> parSujet =
        resultats.stream()
            .collect(
                Collectors.toMap(
                    ResultatDetection::sujet,
                    Function.identity(),
                    (a, b) -> plusRecent(a, b),
                    LinkedHashMap::new));
    if (parSujet.isEmpty()) {
      return new CompteurAlertes(0, 0);
    }
    Map<String, Alerte> existantes =
        alertes
            .findByEtablissementIdAndCodeAndSujetIriIn(
                etablissementId, detection.code(), parSujet.keySet())
            .stream()
            .collect(Collectors.toMap(Alerte::getSujetIri, Function.identity()));
    Enrichisseur enrichisseur = new Enrichisseur(modele);
    int nouvelles = 0;
    int connues = 0;
    for (ResultatDetection resultat : parSujet.values()) {
      Alerte alerte = existantes.get(resultat.sujet());
      if (alerte == null) {
        Constat constat = enrichisseur.constat(detection, resultat, parametres);
        alerte =
            alertes.save(
                new Alerte(
                    etablissementId,
                    detection.code(),
                    resultat.sujet(),
                    constat,
                    gravite,
                    executionId,
                    maintenant));
        evenements.save(
            new EvenementAlerte(
                alerte.getId(),
                TypeEvenement.CREATION,
                EvenementAlerte.SENTINELLE,
                maintenant,
                null,
                null,
                StatutAlerte.NOUVELLE));
        nouvelles++;
      } else if (alerte.getStatut() == StatutAlerte.CLOTUREE) {
        if (reapparue(alerte, resultat)) {
          alerte.rouvrirParDetection(
              enrichisseur.constat(detection, resultat, parametres),
              gravite,
              executionId,
              maintenant);
          evenements.save(
              new EvenementAlerte(
                  alerte.getId(),
                  TypeEvenement.REDETECTION,
                  EvenementAlerte.SENTINELLE,
                  maintenant,
                  "Événement postérieur à la clôture : alerte rouverte.",
                  StatutAlerte.CLOTUREE,
                  StatutAlerte.NOUVELLE));
          nouvelles++;
        } else {
          connues++;
        }
      } else {
        alerte.redetecter(executionId, maintenant);
        connues++;
      }
    }
    return new CompteurAlertes(nouvelles, connues);
  }

  private boolean reapparue(Alerte alerte, ResultatDetection resultat) {
    if (resultat.horodatage() == null) {
      return false;
    }
    return evenements
        .derniereCloture(alerte.getId())
        .map(cloture -> resultat.horodatage().isAfter(cloture))
        .orElse(false);
  }

  private static ResultatDetection plusRecent(ResultatDetection a, ResultatDetection b) {
    Comparator<ResultatDetection> ordre =
        Comparator.comparing(
            ResultatDetection::horodatage, Comparator.nullsFirst(Comparator.naturalOrder()));
    return ordre.compare(b, a) > 0 ? b : a;
  }
}
