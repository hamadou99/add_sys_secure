package sn.sentinelle.detection;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import sn.sentinelle.api.DetectionApi;
import sn.sentinelle.api.modele.Execution;
import sn.sentinelle.api.modele.ExecutionRapport;
import sn.sentinelle.api.modele.ExecutionRapportAlertesParCodeValue;
import sn.sentinelle.api.modele.ParametreRegle;
import sn.sentinelle.api.modele.Regle;
import sn.sentinelle.lot.LotController;
import sn.sentinelle.web.UtilisateurCourant;

/** Routes {@code executions} (L3.6) et {@code regles} (EF-DET-05) de {@code DetectionApi}. */
@RestController
public class DetectionController implements DetectionApi {

  private final ExecutionService executions;
  private final RegleService regles;

  public DetectionController(ExecutionService executions, RegleService regles) {
    this.executions = executions;
    this.regles = regles;
  }

  @Override
  public ResponseEntity<Execution> etablissementsEtabExecutionsPost(String etab) {
    return ResponseEntity.status(HttpStatus.ACCEPTED)
        .body(dto(executions.lancer(etab, UtilisateurCourant.nom())));
  }

  @Override
  public ResponseEntity<List<Execution>> etablissementsEtabExecutionsGet(String etab) {
    return ResponseEntity.ok(
        executions.lister(etab).stream().map(DetectionController::dto).toList());
  }

  @Override
  public ResponseEntity<Execution> etablissementsEtabExecutionsExecutionIdGet(
      String etab, UUID executionId) {
    return ResponseEntity.ok(dto(executions.trouver(etab, executionId)));
  }

  @Override
  public ResponseEntity<List<Regle>> etablissementsEtabReglesGet(String etab) {
    return RegleController.lister(regles, etab);
  }

  @Override
  public ResponseEntity<Regle> etablissementsEtabReglesCodePut(
      String etab, String code, ParametreRegle parametreRegle) {
    return RegleController.modifier(regles, etab, code, parametreRegle);
  }

  public static Execution dto(ExecutionDetection e) {
    Execution dto =
        new Execution()
            .id(e.getId())
            .statut(Execution.StatutEnum.fromValue(e.getStatut().name()))
            .declencheePar(e.getDeclencheePar())
            .debut(LotController.odt(e.getDebut()))
            .fin(LotController.odt(e.getFin()));
    RapportExecution r = e.getRapport();
    if (r != null) {
      ExecutionRapport rapport =
          new ExecutionRapport()
              .triplets(r.triplets() == null ? null : Math.toIntExact(r.triplets()))
              .erreur(r.erreur());
      if (r.dureesMs() != null) {
        r.dureesMs().forEach((k, v) -> rapport.putDureesMsItem(k, Math.toIntExact(v)));
      }
      if (r.alertesParCode() != null) {
        r.alertesParCode()
            .forEach(
                (k, v) ->
                    rapport.putAlertesParCodeItem(
                        k,
                        new ExecutionRapportAlertesParCodeValue()
                            .nouvelles(v.nouvelles())
                            .existantes(v.existantes())));
      }
      dto.rapport(rapport);
    }
    return dto;
  }
}
