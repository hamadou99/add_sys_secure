package sn.sentinelle.alerte;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.jena.rdf.model.Model;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.detection.RapportExecution.CompteurAlertes;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementRepository;
import sn.sentinelle.notification.Notification;
import sn.sentinelle.semantique.DefinitionDetection;
import sn.sentinelle.semantique.Gravite;
import sn.sentinelle.semantique.ResultatDetection;

/** Création et mise à jour des alertes à partir des résultats d'une détection (L3.7). */
@Service
public class AlerteService {

  private final AlerteRepository alertes;
  private final EvenementAlerteRepository evenements;
  private final EtablissementRepository etablissements;
  private final SentinelleProperties proprietes;
  private final ApplicationEventPublisher evenementsApplication;

  public AlerteService(
      AlerteRepository alertes,
      EvenementAlerteRepository evenements,
      EtablissementRepository etablissements,
      SentinelleProperties proprietes,
      ApplicationEventPublisher evenementsApplication) {
    this.alertes = alertes;
    this.evenements = evenements;
    this.etablissements = etablissements;
    this.proprietes = proprietes;
    this.evenementsApplication = evenementsApplication;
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
   * Une alerte nouvelle ou rouverte sans assignation est affectée au référent de l'établissement
   * (EF-REV-06, {@code sentinelle.revue.referents}) : volet A au DPO, volet B au RSSI.
   *
   * <p>Un sujet présent sur plusieurs lignes (A06 : une ligne par jour) donne une seule alerte,
   * avec la ligne la plus récente.
   *
   * <p>Les alertes CRITIQUES nouvelles ou rouvertes donnent un courriel (EF-REV-07), envoyé après
   * la validation de la transaction.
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
    String codeEtablissement =
        etablissements.findById(etablissementId).map(Etablissement::getCode).orElse(null);
    String referent =
        codeEtablissement == null
            ? null
            : proprietes.revue().referent(codeEtablissement, detection.code());
    List<Notification.AlerteAssignee> critiques = new ArrayList<>();
    int nouvelles = 0;
    int connues = 0;
    for (ResultatDetection resultat : parSujet.values()) {
      Alerte alerte = existantes.get(resultat.sujet());
      if (alerte == null) {
        Constat constat = enrichisseur.constat(detection, resultat, parametres);
        alerte =
            new Alerte(
                etablissementId,
                detection.code(),
                resultat.sujet(),
                constat,
                gravite,
                executionId,
                maintenant);
        // Assignée avant l'insertion : une alerte nouvelle reste en version 0.
        boolean affectee = referent != null;
        if (affectee) {
          alerte.assigner(referent);
        }
        alerte = alertes.save(alerte);
        evenements.save(
            new EvenementAlerte(
                alerte.getId(),
                TypeEvenement.CREATION,
                EvenementAlerte.SENTINELLE,
                maintenant,
                null,
                null,
                StatutAlerte.NOUVELLE));
        if (affectee) {
          evenementAffectation(alerte, maintenant);
        }
        critique(alerte, critiques);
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
          affecter(alerte, referent, maintenant);
          critique(alerte, critiques);
          nouvelles++;
        } else {
          connues++;
        }
      } else {
        alerte.redetecter(executionId, maintenant);
        connues++;
      }
    }
    if (!critiques.isEmpty() && codeEtablissement != null) {
      evenementsApplication.publishEvent(
          new Notification.AlertesCritiques(
              codeEtablissement, detection.code(), detection.libelle(), critiques));
    }
    return new CompteurAlertes(nouvelles, connues);
  }

  private static void critique(Alerte alerte, List<Notification.AlerteAssignee> critiques) {
    if (alerte.getGravite() == Gravite.CRITIQUE) {
      critiques.add(new Notification.AlerteAssignee(alerte.getId(), alerte.getAssigneeA()));
    }
  }

  private void affecter(Alerte alerte, String referent, Instant maintenant) {
    if (referent == null || alerte.getAssigneeA() != null) {
      return;
    }
    alerte.assigner(referent);
    evenementAffectation(alerte, maintenant);
  }

  private void evenementAffectation(Alerte alerte, Instant maintenant) {
    evenements.save(
        new EvenementAlerte(
            alerte.getId(),
            TypeEvenement.ASSIGNATION,
            EvenementAlerte.SENTINELLE,
            maintenant,
            "Affectation automatique à " + alerte.getAssigneeA() + ".",
            alerte.getStatut(),
            alerte.getStatut()));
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
