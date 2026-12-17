package sn.sentinelle.detection;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.ResourceFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import sn.sentinelle.alerte.AlerteService;
import sn.sentinelle.config.AsyncConfiguration;
import sn.sentinelle.detection.RapportExecution.CompteurAlertes;
import sn.sentinelle.detection.VerrouExecution.Verrou;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.semantique.ActifsSemantiques;
import sn.sentinelle.semantique.DefinitionDetection;
import sn.sentinelle.semantique.MagasinFaits;
import sn.sentinelle.semantique.MoteurDetection;
import sn.sentinelle.semantique.MoteurRegles;
import sn.sentinelle.semantique.ResultatDetection;
import sn.sentinelle.semantique.ResultatRegle;
import sn.sentinelle.web.ConflitException;
import sn.sentinelle.web.IntrouvableException;

/**
 * Exécutions de détection (L3.6, EF-DET-01, docs/03 §4). Une seule exécution à la fois par
 * établissement ({@link VerrouExecution}) : une demande pendant une exécution reçoit {@code 409}.
 * La chaîne s'exécute sur le pool {@link AsyncConfiguration#POOL_DETECTION}.
 */
@Service
public class ExecutionService {

  private static final Logger LOG = LoggerFactory.getLogger(ExecutionService.class);

  private final EtablissementService etablissements;
  private final ExecutionDetectionRepository executions;
  private final RegleService regles;
  private final AlerteService alertes;
  private final VerrouExecution verrou;
  private final ActifsSemantiques actifs;
  private final MagasinFaits magasin;
  private final MoteurRegles moteurRegles;
  private final MoteurDetection moteurDetection;
  private final TaskExecutor pool;
  private final Clock horloge;

  public ExecutionService(
      EtablissementService etablissements,
      ExecutionDetectionRepository executions,
      RegleService regles,
      AlerteService alertes,
      VerrouExecution verrou,
      ActifsSemantiques actifs,
      MagasinFaits magasin,
      MoteurRegles moteurRegles,
      MoteurDetection moteurDetection,
      @Qualifier(AsyncConfiguration.POOL_DETECTION) TaskExecutor pool,
      Clock horloge) {
    this.etablissements = etablissements;
    this.executions = executions;
    this.regles = regles;
    this.alertes = alertes;
    this.verrou = verrou;
    this.actifs = actifs;
    this.magasin = magasin;
    this.moteurRegles = moteurRegles;
    this.moteurDetection = moteurDetection;
    this.pool = pool;
    this.horloge = horloge;
  }

  /**
   * Lance une exécution ; elle est renvoyée à l'état {@code EN_COURS} et se poursuit en
   * arrière-plan.
   *
   * @throws ConflitException si une exécution est déjà en cours pour cet établissement
   */
  public ExecutionDetection lancer(String codeEtablissement, String declencheePar) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    Verrou pris =
        verrou
            .tenter(etab.getCode())
            .orElseThrow(
                () ->
                    new ConflitException(
                        "Une exécution est déjà en cours pour l'établissement « "
                            + etab.getCode()
                            + " »."));
    ExecutionDetection execution;
    try {
      execution =
          executions.save(new ExecutionDetection(etab.getId(), declencheePar, horloge.instant()));
    } catch (RuntimeException e) {
      pris.close();
      throw e;
    }
    UUID id = execution.getId();
    try {
      pool.execute(
          () -> {
            try (pris) {
              executer(id, etab);
            }
          });
    } catch (RejectedExecutionException e) {
      pris.close();
      terminerEnEchec(id, "File d'attente des exécutions pleine.");
      throw new ConflitException("Trop d'exécutions en attente ; réessayer plus tard.");
    }
    return execution;
  }

  public List<ExecutionDetection> lister(String codeEtablissement) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    return executions.findTop100ByEtablissementIdOrderByDebutDesc(etab.getId());
  }

  public ExecutionDetection trouver(String codeEtablissement, UUID id) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    return executions
        .findByIdAndEtablissementId(id, etab.getId())
        .orElseThrow(() -> new IntrouvableException("Exécution introuvable : " + id));
  }

  /** Chaîne docs/03 §4, étapes 2 à 6. */
  void executer(UUID id, Etablissement etab) {
    ExecutionDetection execution = executions.findById(id).orElseThrow();
    Instant debut = execution.getDebut();
    Map<String, Long> durees = new LinkedHashMap<>();
    Map<String, CompteurAlertes> parCode = new LinkedHashMap<>();
    Long triplets = null;
    try {
      long t0 = System.nanoTime();
      Model modele = actifs.modeleExecution(magasin.copier(etab.getCode()));
      durees.put("chargement", ms(t0));
      for (ResultatRegle r : moteurRegles.appliquer(modele)) {
        durees.put("regles/" + r.fichier(), r.duree().toMillis());
      }
      triplets = modele.size();
      for (ConfigurationRegle config : regles.configurations(etab.getId())) {
        if (!config.actif()) {
          continue;
        }
        DefinitionDetection detection = actifs.detection(config.regle().getCode());
        long t = System.nanoTime();
        List<ResultatDetection> resultats =
            moteurDetection.executer(detection, modele, parametres(detection, config, debut));
        durees.put("detection/" + detection.code(), ms(t));
        t = System.nanoTime();
        CompteurAlertes compteur =
            alertes.rapprocher(
                etab.getId(),
                detection,
                config.gravite(),
                config.parametres(),
                resultats,
                modele,
                id,
                debut);
        durees.merge("rapprochement", ms(t), Long::sum);
        parCode.put(detection.code(), compteur);
      }
      execution.terminer(new RapportExecution(triplets, durees, parCode, null), horloge.instant());
      executions.save(execution);
      LOG.info("Execution {} for {} finished: {}", id, etab.getCode(), parCode);
    } catch (RuntimeException e) {
      LOG.error("Execution {} for {} failed", id, etab.getCode(), e);
      execution.terminer(new RapportExecution(triplets, durees, parCode, null), horloge.instant());
      execution.echouer(
          e.getMessage() == null ? e.getClass().getName() : e.getMessage(), horloge.instant());
      executions.save(execution);
    }
  }

  /**
   * Paramètres liés à la requête (docs/05 §2) : {@code ?seuil}, {@code ?dateReference} (début de
   * l'exécution), {@code ?dateLimite} ({@code dateReference − joursInactivite}).
   */
  static Map<String, RDFNode> parametres(
      DefinitionDetection detection, ConfigurationRegle config, Instant dateReference) {
    Map<String, RDFNode> liees = new LinkedHashMap<>();
    if (detection.parametres().contains("seuil")) {
      liees.put(
          "seuil",
          ResourceFactory.createTypedLiteral(
              String.valueOf(entier(config, RegleService.SEUIL)), XSDDatatype.XSDinteger));
    }
    if (detection.parametres().contains("dateReference")) {
      liees.put("dateReference", dateTime(dateReference));
    }
    if (detection.parametres().contains("dateLimite")) {
      Duration jours = Duration.ofDays(entier(config, RegleService.JOURS_INACTIVITE));
      liees.put("dateLimite", dateTime(dateReference.minus(jours)));
    }
    return liees;
  }

  private static int entier(ConfigurationRegle config, String nom) {
    return ((Number) config.parametres().get(nom)).intValue();
  }

  private static RDFNode dateTime(Instant instant) {
    return ResourceFactory.createTypedLiteral(instant.toString(), XSDDatatype.XSDdateTime);
  }

  private void terminerEnEchec(UUID id, String message) {
    executions
        .findById(id)
        .ifPresent(
            e -> {
              e.echouer(message, horloge.instant());
              executions.save(e);
            });
  }

  private static long ms(long depuisNanos) {
    return (System.nanoTime() - depuisNanos) / 1_000_000;
  }
}
