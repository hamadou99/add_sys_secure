package sn.sentinelle.journal;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import sn.sentinelle.api.AdministrationApi;
import sn.sentinelle.api.modele.JournalAuditVerificationGet200Response;
import sn.sentinelle.api.modele.PageJournal;
import sn.sentinelle.api.modele.PageJournalContenuInner;
import sn.sentinelle.securite.Utilisateur;
import sn.sentinelle.web.InterditException;
import sn.sentinelle.web.UtilisateurCourant;

/**
 * Journal d'audit de l'outil (EF-ADM-03, L5.5) : consultation, limitée aux établissements du jeton,
 * et vérification de la chaîne de hachage.
 */
@RestController
public class JournalController implements AdministrationApi {

  private final JournalAuditService journal;

  public JournalController(JournalAuditService journal) {
    this.journal = journal;
  }

  @Override
  public ResponseEntity<PageJournal> journalAuditGet(
      String etab, String utilisateur, OffsetDateTime depuis, Integer page, Integer taille) {
    Utilisateur u = UtilisateurCourant.exiger();
    Set<String> etablissements = new TreeSet<>(u.etablissements());
    if (etab != null && !etab.isBlank()) {
      if (!u.voit(etab)) {
        throw new InterditException("Établissement non autorisé : " + etab);
      }
      etablissements = Set.of(etab);
    }
    JournalAuditService.PageJournal resultat =
        journal.lister(
            etablissements, utilisateur, depuis == null ? null : depuis.toInstant(), page, taille);
    return ResponseEntity.ok(
        new PageJournal()
            .contenu(
                resultat.contenu().stream()
                    .map(
                        e ->
                            new PageJournalContenuInner()
                                .id(Math.toIntExact(e.id()))
                                .horodatage(e.horodatage().atOffset(ZoneOffset.UTC))
                                .utilisateur(e.utilisateur())
                                .etablissement(e.etablissement())
                                .action(e.action())
                                .ressource(e.ressource())
                                .resultat(e.resultat()))
                    .toList())
            .total(Math.toIntExact(resultat.total()))
            .page(page));
  }

  @Override
  public ResponseEntity<JournalAuditVerificationGet200Response> journalAuditVerificationGet() {
    JournalAuditService.Verification v = journal.verifier();
    return ResponseEntity.ok(
        new JournalAuditVerificationGet200Response()
            .integre(v.integre())
            .entreesVerifiees(Math.toIntExact(v.entreesVerifiees()))
            .premiereRupture(
                v.premiereRupture() == null ? null : Math.toIntExact(v.premiereRupture())));
  }
}
