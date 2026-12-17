package sn.sentinelle.alerte;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import sn.sentinelle.api.AlertesApi;
import sn.sentinelle.api.modele.AlerteDetail;
import sn.sentinelle.api.modele.AlerteDetailAllOfEvenements;
import sn.sentinelle.api.modele.AlerteResume;
import sn.sentinelle.api.modele.Gravite;
import sn.sentinelle.api.modele.PageAlertes;
import sn.sentinelle.api.modele.Qualification;
import sn.sentinelle.api.modele.StatutAlerte;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.ingestion.IriPivot;
import sn.sentinelle.lot.LotController;
import sn.sentinelle.web.InvalideException;

/**
 * Routes de lecture des alertes (L3.8). Les transitions et « Mes alertes » arrivent au lot 5 (L5.3,
 * L5.4) : les méthodes par défaut de {@link AlertesApi} répondent {@code 501} d'ici là.
 */
@RestController
public class AlerteController implements AlertesApi {

  private final ConsultationAlertes consultation;
  private final SentinelleProperties proprietes;

  public AlerteController(ConsultationAlertes consultation, SentinelleProperties proprietes) {
    this.consultation = consultation;
    this.proprietes = proprietes;
  }

  @Override
  public ResponseEntity<PageAlertes> etablissementsEtabAlertesGet(
      String etab,
      List<String> code,
      String volet,
      List<Gravite> gravite,
      List<StatutAlerte> statut,
      OffsetDateTime depuis,
      OffsetDateTime jusqua,
      String personne,
      String service,
      Boolean regrouperParSujet,
      String tri,
      Integer page,
      Integer taille) {
    FiltreAlertes filtre =
        filtre(
            etab,
            code,
            volet,
            gravite,
            statut,
            depuis,
            jusqua,
            personne,
            service,
            regrouperParSujet,
            tri);
    ConsultationAlertes.PageAlertes resultat = consultation.rechercher(etab, filtre, page, taille);
    return ResponseEntity.ok(
        new PageAlertes()
            .contenu(
                resultat.page().getContent().stream()
                    .map(
                        a ->
                            resume(
                                a,
                                resultat.libelles().get(a.getCode()),
                                resultat.autresCodes().getOrDefault(a.getId(), List.of())))
                    .toList())
            .total(Math.toIntExact(resultat.page().getTotalElements()))
            .page(page));
  }

  @Override
  public ResponseEntity<String> etablissementsEtabAlertesExportGet(
      String etab,
      List<String> code,
      String volet,
      List<Gravite> gravite,
      List<StatutAlerte> statut,
      OffsetDateTime depuis,
      OffsetDateTime jusqua,
      String personne,
      String service,
      Boolean regrouperParSujet,
      String tri) {
    FiltreAlertes filtre =
        filtre(
            etab,
            code,
            volet,
            gravite,
            statut,
            depuis,
            jusqua,
            personne,
            service,
            regrouperParSujet,
            tri);
    String csv = consultation.exporter(etab, filtre);
    return ResponseEntity.ok()
        .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment().filename("alertes-" + etab + ".csv").build().toString())
        .body(csv);
  }

  @Override
  public ResponseEntity<AlerteDetail> alertesAlerteIdGet(UUID alerteId) {
    ConsultationAlertes.DetailAlerte d = consultation.detail(alerteId);
    Alerte a = d.alerte();
    AlerteDetail dto =
        new AlerteDetail()
            .id(a.getId())
            .code(a.getCode())
            .libelle(d.libelle())
            .gravite(Gravite.fromValue(a.getGravite().name()))
            .statut(StatutAlerte.fromValue(a.getStatut().name()))
            .sujetType(AlerteDetail.SujetTypeEnum.fromValue(a.getSujetType().name()))
            .sujetIdSource(a.getSujetIdSource())
            .personneNom(a.getPersonneNom())
            .personneService(a.getPersonneService())
            .horodatageEvenement(LotController.odt(a.getHorodatageEvenement()))
            .details(a.getDetails())
            .assigneeA(a.getAssigneeA())
            .autresCodesMemeSujet(d.autresCodes())
            .qualification(
                a.getQualification() == null
                    ? null
                    : Qualification.fromValue(a.getQualification().name()))
            .preuve(new java.util.LinkedHashMap<>(a.getPreuve()))
            .premiereDetectionLe(LotController.odt(a.getPremiereDetectionLe()))
            .derniereDetectionLe(LotController.odt(a.getDerniereDetectionLe()))
            // TODO(L5.3) : actions calculées par AlerteWorkflow pour l'utilisateur courant.
            .actionsPossibles(List.of())
            .evenements(
                d.evenements().stream()
                    .map(
                        e ->
                            new AlerteDetailAllOfEvenements()
                                .type(e.getType().name())
                                .acteur(e.getActeur())
                                .horodatage(LotController.odt(e.getHorodatage()))
                                .contenu(e.getContenu())
                                .statutAvant(
                                    e.getStatutAvant() == null ? null : e.getStatutAvant().name())
                                .statutApres(
                                    e.getStatutApres() == null ? null : e.getStatutApres().name()))
                    .toList())
            .version(Math.toIntExact(a.getVersion()));
    return ResponseEntity.ok(dto);
  }

  static AlerteResume resume(Alerte a, String libelle, List<String> autresCodes) {
    return new AlerteResume()
        .id(a.getId())
        .code(a.getCode())
        .libelle(libelle)
        .gravite(Gravite.fromValue(a.getGravite().name()))
        .statut(StatutAlerte.fromValue(a.getStatut().name()))
        .sujetType(AlerteResume.SujetTypeEnum.fromValue(a.getSujetType().name()))
        .sujetIdSource(a.getSujetIdSource())
        .personneNom(a.getPersonneNom())
        .personneService(a.getPersonneService())
        .horodatageEvenement(LotController.odt(a.getHorodatageEvenement()))
        .details(a.getDetails())
        .assigneeA(a.getAssigneeA())
        .autresCodesMemeSujet(autresCodes);
  }

  private FiltreAlertes filtre(
      String etab,
      List<String> code,
      String volet,
      List<Gravite> gravite,
      List<StatutAlerte> statut,
      OffsetDateTime depuis,
      OffsetDateTime jusqua,
      String personne,
      String service,
      Boolean regrouperParSujet,
      String tri) {
    if (volet != null && !volet.equals("A") && !volet.equals("B")) {
      throw new InvalideException("Volet inconnu : " + volet + " (A ou B).");
    }
    FiltreAlertes.Tri ordre;
    try {
      ordre = tri == null ? null : FiltreAlertes.Tri.valueOf(tri.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new InvalideException("Tri inconnu : " + tri + " (gravite, horodatage ou statut).");
    }
    return new FiltreAlertes(
        code,
        volet,
        gravite == null
            ? null
            : gravite.stream()
                .map(g -> sn.sentinelle.semantique.Gravite.valueOf(g.getValue()))
                .toList(),
        statut == null
            ? null
            : statut.stream()
                .map(s -> sn.sentinelle.alerte.StatutAlerte.valueOf(s.getValue()))
                .toList(),
        depuis == null ? null : depuis.toInstant(),
        jusqua == null ? null : jusqua.toInstant(),
        personne == null || personne.isBlank()
            ? null
            : IriPivot.pour(proprietes.iriBase(), etab).iri("personne", personne),
        service == null || service.isBlank() ? null : service,
        Boolean.TRUE.equals(regrouperParSujet),
        ordre);
  }
}
