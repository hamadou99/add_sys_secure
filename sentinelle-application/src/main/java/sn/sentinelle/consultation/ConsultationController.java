package sn.sentinelle.consultation;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import sn.sentinelle.api.ConsultationsApi;
import sn.sentinelle.api.modele.Tableau;
import sn.sentinelle.api.modele.TableauDeBord;
import sn.sentinelle.api.modele.TableauDeBordTendanceInner;
import sn.sentinelle.conformite.RapportConformite;
import sn.sentinelle.conformite.RapportConformiteHtml;
import sn.sentinelle.conformite.RapportConformiteService;
import sn.sentinelle.detection.DetectionController;
import sn.sentinelle.securite.PerimetreAlertes;
import sn.sentinelle.web.UtilisateurCourant;

/**
 * Tableau de bord, consultations C01 à C05 (L6.2, L6.6) et rapport de conformité (L7.2). Rôles :
 * {@code MatriceAcces}.
 */
@RestController
public class ConsultationController implements ConsultationsApi {

  private final TableauDeBordService tableauDeBord;
  private final ConsultationService consultations;
  private final RapportConformiteService rapports;

  public ConsultationController(
      TableauDeBordService tableauDeBord,
      ConsultationService consultations,
      RapportConformiteService rapports) {
    this.tableauDeBord = tableauDeBord;
    this.consultations = consultations;
    this.rapports = rapports;
  }

  /**
   * Rapport de conformité (EF-CON-06) : document HTML autonome. Sa propre politique de sécurité
   * n'autorise que la feuille de style intégrée (aucun script, aucune ressource externe).
   */
  @Override
  public ResponseEntity<String> etablissementsEtabRapportConformiteGet(
      String etab, LocalDate debut, LocalDate fin) {
    RapportConformite r = rapports.calculer(etab, debut, fin, UtilisateurCourant.exiger());
    String nom =
        "rapport-conformite-" + r.etablissementCode() + "-" + r.debut() + "_" + r.fin() + ".html";
    return ResponseEntity.ok()
        .contentType(new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8))
        .cacheControl(CacheControl.noStore())
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.inline().filename(nom).build().toString())
        .header(
            "Content-Security-Policy",
            "default-src 'none'; style-src 'unsafe-inline'; img-src data:; base-uri 'none';"
                + " form-action 'none'")
        .body(RapportConformiteHtml.rendre(r));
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
