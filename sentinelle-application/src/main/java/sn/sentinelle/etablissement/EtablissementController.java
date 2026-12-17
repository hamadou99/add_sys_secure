package sn.sentinelle.etablissement;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import sn.sentinelle.api.EtablissementsApi;
import sn.sentinelle.api.modele.EtablissementCreation;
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

  public EtablissementController(EtablissementService service) {
    this.service = service;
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
