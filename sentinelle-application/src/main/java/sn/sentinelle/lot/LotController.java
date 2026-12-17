package sn.sentinelle.lot;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import sn.sentinelle.api.IngestionApi;
import sn.sentinelle.api.modele.Lot;
import sn.sentinelle.api.modele.LotRapportQualiteInner;
import sn.sentinelle.api.modele.LotRejetsInner;
import sn.sentinelle.api.modele.PageLots;
import sn.sentinelle.api.modele.TypeFichier;
import sn.sentinelle.web.UtilisateurCourant;

/** Routes {@code /etablissements/{etab}/lots} (L3.4). */
@RestController
public class LotController implements IngestionApi {

  private final IngestionService service;

  public LotController(IngestionService service) {
    this.service = service;
  }

  @Override
  public ResponseEntity<Lot> etablissementsEtabLotsPost(
      String etab, TypeFichier type, MultipartFile fichier) {
    LotIngestion lot;
    try (InputStream flux = fichier.getInputStream()) {
      lot =
          service.deposer(
              etab,
              TypeLot.valueOf(type.getValue()),
              fichier.getOriginalFilename(),
              flux,
              UtilisateurCourant.nom());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return ResponseEntity.status(HttpStatus.ACCEPTED).body(dto(lot));
  }

  @Override
  public ResponseEntity<PageLots> etablissementsEtabLotsGet(
      String etab, Integer page, Integer taille) {
    Page<LotIngestion> resultat = service.lister(etab, page, taille);
    return ResponseEntity.ok(
        new PageLots()
            .contenu(resultat.map(LotController::dto).toList())
            .total(Math.toIntExact(resultat.getTotalElements()))
            .page(page));
  }

  @Override
  public ResponseEntity<Lot> etablissementsEtabLotsLotIdGet(String etab, UUID lotId) {
    return ResponseEntity.ok(dto(service.trouver(etab, lotId)));
  }

  static Lot dto(LotIngestion lot) {
    return new Lot()
        .id(lot.getId())
        .type(TypeFichier.fromValue(lot.getType().name()))
        .nomFichier(lot.getNomFichier())
        .empreinteSha256(lot.getEmpreinteSha256())
        .statut(Lot.StatutEnum.fromValue(lot.getStatut().name()))
        .nbLignes(lot.getNbLignes())
        .nbRejets(lot.getNbRejets())
        .nbTriplets(lot.getNbTriplets())
        .rejets(
            lot.getRejets().stream()
                .map(r -> new LotRejetsInner().ligne(Math.toIntExact(r.ligne())).motif(r.motif()))
                .toList())
        .rapportQualite(
            lot.getRapportQualite().stream()
                .map(
                    v ->
                        new LotRapportQualiteInner()
                            .noeud(v.noeud())
                            .chemin(v.chemin())
                            .message(v.message())
                            .severite(v.severite()))
                .toList())
        .deposePar(lot.getDeposePar())
        .recuLe(odt(lot.getRecuLe()))
        .termineLe(odt(lot.getTermineLe()));
  }

  public static OffsetDateTime odt(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
