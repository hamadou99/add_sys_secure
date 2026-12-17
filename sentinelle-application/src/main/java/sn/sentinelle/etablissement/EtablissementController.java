package sn.sentinelle.etablissement;

import java.time.ZoneOffset;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import sn.sentinelle.api.EtablissementsApi;
import sn.sentinelle.api.modele.BilanPurge;
import sn.sentinelle.api.modele.EtablissementCreation;
import sn.sentinelle.conservation.PurgeService;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.Utilisateur;
import sn.sentinelle.web.UtilisateurCourant;

/**
 * Routes {@code /etablissements} (L3.3). La création est réservée à {@code ADMIN_PLATEFORME}
 * ({@code MatriceAcces}) ; la liste ne montre que les établissements du jeton, sauf à
 * l'administrateur de la plateforme qui les voit tous (docs/07 §2).
 */
@RestController
public class EtablissementController implements EtablissementsApi {

  private final EtablissementService service;
  private final PurgeService purge;

  public EtablissementController(EtablissementService service, PurgeService purge) {
    this.service = service;
    this.purge = purge;
  }

  /** Purge à la demande (L7.4) ; le planificateur la lance aussi chaque nuit. */
  @Override
  public ResponseEntity<BilanPurge> etablissementsEtabPurgesPost(String etab) {
    PurgeService.Bilan b = purge.purger(etab, UtilisateurCourant.nom());
    return ResponseEntity.ok(
        new BilanPurge()
            .limite(b.limite().atOffset(ZoneOffset.UTC))
            .conservationMois(b.conservationMois())
            .acces(Math.toIntExact(b.acces()))
            .sessions(Math.toIntExact(b.sessions()))
            .relationsDeSoin(Math.toIntExact(b.relationsDeSoin()))
            .triplets(Math.toIntExact(b.triplets()))
            .alertes(Math.toIntExact(b.alertes()))
            .lots(Math.toIntExact(b.lots())));
  }

  @Override
  public ResponseEntity<List<sn.sentinelle.api.modele.Etablissement>> etablissementsGet() {
    Utilisateur u = UtilisateurCourant.exiger();
    return ResponseEntity.ok(
        service.lister().stream()
            .filter(e -> u.a(Role.ADMIN_PLATEFORME) || u.voit(e.getCode()))
            .map(EtablissementController::dto)
            .toList());
  }

  @Override
  public ResponseEntity<sn.sentinelle.api.modele.Etablissement> etablissementsPost(
      EtablissementCreation creation) {
    Etablissement cree =
        service.creer(
            creation.getCode(),
            creation.getNom(),
            creation.getFuseau(),
            creation.getConservationMois());
    return ResponseEntity.status(HttpStatus.CREATED).body(dto(cree));
  }

  static sn.sentinelle.api.modele.Etablissement dto(Etablissement e) {
    return new sn.sentinelle.api.modele.Etablissement()
        .code(e.getCode())
        .nom(e.getNom())
        .fuseau(e.getFuseau())
        .conservationMois(e.getConservationMois());
  }
}
