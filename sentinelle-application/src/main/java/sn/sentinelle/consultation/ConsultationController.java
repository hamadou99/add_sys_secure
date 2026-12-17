package sn.sentinelle.consultation;

import java.math.BigDecimal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import sn.sentinelle.api.ConsultationsApi;
import sn.sentinelle.api.modele.Tableau;
import sn.sentinelle.api.modele.TableauDeBord;
import sn.sentinelle.api.modele.TableauDeBordTendanceInner;
import sn.sentinelle.detection.DetectionController;
import sn.sentinelle.securite.PerimetreAlertes;
import sn.sentinelle.web.UtilisateurCourant;

/** Tableau de bord et consultations C01 à C05 (L6.2, L6.6). Rôles : {@code MatriceAcces}. */
@RestController
public class ConsultationController implements ConsultationsApi {

  private final TableauDeBordService tableauDeBord;
  private final ConsultationService consultations;

  public ConsultationController(
      TableauDeBordService tableauDeBord, ConsultationService consultations) {
    this.tableauDeBord = tableauDeBord;
    this.consultations = consultations;
  }

  @Override
  public ResponseEntity<TableauDeBord> etablissementsEtabTableauDeBordGet(
      String etab, Integer jours) {
    TableauDeBordService.Indicateurs i =
        tableauDeBord.calculer(
            etab,
            PerimetreAlertes.lecture(UtilisateurCourant.exiger()),
            jours == null ? 30 : jours);
    TableauDeBord dto =
        new TableauDeBord()
            .ouvertesParGravite(i.ouvertesParGravite())
            .ouvertesParVolet(i.ouvertesParVolet())
            .delaiMedianTraitementHeures(
                i.delaiMedianHeures() == null ? null : BigDecimal.valueOf(i.delaiMedianHeures()));
    i.tendance()
        .forEach(
            j ->
                dto.addTendanceItem(
                    new TableauDeBordTendanceInner()
                        .jour(j.jour())
                        .nouvelles(j.nouvelles())
                        .cloturees(j.cloturees())));
    i.tauxFauxPositifsParCode()
        .forEach((code, t) -> dto.putTauxFauxPositifsParCodeItem(code, BigDecimal.valueOf(t)));
    i.derniereExecution().map(DetectionController::dto).ifPresent(dto::derniereExecution);
    return ResponseEntity.ok(dto);
  }

  @Override
  public ResponseEntity<Tableau> etablissementsEtabConsultationsEquipeSoinGet(
      String patient, String etab) {
    return ResponseEntity.ok(dto(consultations.equipeSoin(etab, patient)));
  }

  @Override
  public ResponseEntity<Tableau> etablissementsEtabConsultationsPolitiquesGet(String etab) {
    return ResponseEntity.ok(dto(consultations.politiques(etab)));
  }

  @Override
  public ResponseEntity<Tableau> etablissementsEtabConsultationsAccesRefusesGet(String etab) {
    return ResponseEntity.ok(dto(consultations.accesRefuses(etab)));
  }

  @Override
  public ResponseEntity<Tableau> etablissementsEtabConsultationsStatistiquesGet(String etab) {
    return ResponseEntity.ok(dto(consultations.statistiques(etab)));
  }

  @Override
  public ResponseEntity<Tableau> etablissementsEtabConsultationsPisteAuditGet(
      String dossier, String etab) {
    return ResponseEntity.ok(dto(consultations.pisteAudit(etab, dossier)));
  }

  private static Tableau dto(ConsultationService.Resultat r) {
    return new Tableau().colonnes(r.colonnes()).lignes(r.lignes());
  }
}
