package sn.sentinelle.alerte;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementRepository;
import sn.sentinelle.ingestion.IriPivot;
import sn.sentinelle.journal.ContexteJournal;
import sn.sentinelle.notification.Notification;
import sn.sentinelle.securite.PerimetreAlertes;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.Utilisateur;
import sn.sentinelle.web.ConflitException;
import sn.sentinelle.web.InterditException;
import sn.sentinelle.web.IntrouvableException;

/**
 * Circuit de revue (L5.4) : transitions, réponses des professionnels, « Mes alertes ». Chaque
 * action est horodatée et attribuée par un événement de l'historique (EF-REV-03).
 */
@Service
public class RevueAlertes {

  /** États dans lesquels la personne concernée voit son alerte (docs/07 §2). */
  public static final Set<StatutAlerte> ETATS_PROFESSIONNEL =
      EnumSet.of(StatutAlerte.JUSTIFICATION_DEMANDEE, StatutAlerte.JUSTIFICATION_RECUE);

  private final AlerteRepository alertes;
  private final EvenementAlerteRepository evenements;
  private final EtablissementRepository etablissements;
  private final SentinelleProperties proprietes;
  private final Clock horloge;
  private final ApplicationEventPublisher evenementsApplication;

  public RevueAlertes(
      AlerteRepository alertes,
      EvenementAlerteRepository evenements,
      EtablissementRepository etablissements,
      SentinelleProperties proprietes,
      Clock horloge,
      ApplicationEventPublisher evenementsApplication) {
    this.evenementsApplication = evenementsApplication;
    this.alertes = alertes;
    this.evenements = evenements;
    this.etablissements = etablissements;
    this.proprietes = proprietes;
    this.horloge = horloge;
  }

  /**
   * Alerte lisible par l'utilisateur : établissement du jeton et périmètre du rôle (docs/07 §2).
   *
   * @throws IntrouvableException si l'alerte n'existe pas ou n'est pas visible (docs/06 : ne pas
   *     révéler son existence)
   */
  @Transactional(readOnly = true)
  public Alerte lisible(UUID id, Utilisateur u) {
    Alerte a = alertes.findById(id).orElseThrow(() -> new IntrouvableException(introuvable(id)));
    return verifierLecture(a, u);
  }

  /** Situation de l'alerte vue par l'utilisateur, pour {@link AlerteWorkflow}. */
  public Set<ActionRevue> actionsPossibles(Alerte a, Utilisateur u) {
    return AlerteWorkflow.actionsPossibles(u, situation(a, u));
  }

  /**
   * Applique une action du circuit de revue.
   *
   * @param version version connue du client (verrou optimiste, docs/06)
   * @throws IntrouvableException alerte absente ou invisible
   * @throws InterditException rôle insuffisant
   * @throws ConflitException version périmée ou transition invalide
   */
  @Transactional
  public Alerte appliquer(
      UUID id, ActionRevue action, long version, AlerteWorkflow.Saisie saisie, Utilisateur u) {
    Alerte a = alertes.verrouiller(id).orElseThrow(() -> new IntrouvableException(introuvable(id)));
    verifierLecture(a, u);
    // Rôle d'abord (403), puis version (409), puis état et données (AlerteWorkflow).
    AlerteWorkflow.verifierRole(u, action, situation(a, u));
    if (a.getVersion() != version) {
      throw new ConflitException(
          "L'alerte a été modifiée entre-temps (version "
              + a.getVersion()
              + ", reçue "
              + version
              + ") : rechargez-la.");
    }
    return executer(a, action, saisie, u);
  }

  /**
   * Réponse de la personne concernée à une demande de justification (EF-REV-04).
   *
   * @throws IntrouvableException alerte absente
   * @throws InterditException l'utilisateur n'est pas la personne concernée
   * @throws ConflitException aucune justification n'est demandée
   */
  @Transactional
  public Alerte repondre(UUID id, String texte, Utilisateur u) {
    Alerte a = alertes.verrouiller(id).orElseThrow(() -> new IntrouvableException(introuvable(id)));
    ContexteJournal.etablissement(code(a));
    return executer(a, ActionRevue.REPONDRE, new AlerteWorkflow.Saisie(texte, null, null), u);
  }

  /** Une alerte vue par la personne concernée, avec la dernière demande qui lui est adressée. */
  public record AlertePersonnelle(Alerte alerte, EvenementAlerte demande) {}

  /** « Mes alertes » : alertes où une justification est demandée à l'utilisateur, ou reçue. */
  @Transactional(readOnly = true)
  public List<AlertePersonnelle> mesAlertes(Utilisateur u) {
    if (!u.a(Role.PROFESSIONNEL) || u.personneId() == null) {
      return List.of();
    }
    List<AlertePersonnelle> resultat = new ArrayList<>();
    for (String code : u.etablissements().stream().sorted().toList()) {
      etablissements
          .findByCode(code)
          .ifPresent(
              etab ->
                  alertes
                      .findByEtablissementIdAndPersonneIriAndStatutInOrderByHorodatageEvenementDesc(
                          etab.getId(), personneIri(code, u), ETATS_PROFESSIONNEL)
                      .forEach(a -> resultat.add(new AlertePersonnelle(a, derniereDemande(a)))));
    }
    return resultat;
  }

  private Alerte executer(
      Alerte a, ActionRevue action, AlerteWorkflow.Saisie saisie, Utilisateur u) {
    StatutAlerte avant = a.getStatut();
    StatutAlerte apres = AlerteWorkflow.verifier(u, action, situation(a, u), saisie);
    a.transiter(apres, saisie.qualification());
    String contenu = saisie.commentaire();
    if (action == ActionRevue.ASSIGNER) {
      a.assigner(saisie.assignee().strip());
      contenu = "Assignée à " + a.getAssigneeA() + (contenu == null ? "." : ". " + contenu);
    } else if (action == ActionRevue.CLORE) {
      contenu = "[" + saisie.qualification() + "]" + (contenu == null ? "" : " " + contenu);
    }
    Instant maintenant = horloge.instant();
    evenements.save(
        new EvenementAlerte(a.getId(), type(action), u.nom(), maintenant, contenu, avant, apres));
    alertes.flush();
    if (action == ActionRevue.DEMANDER_JUSTIFICATION || action == ActionRevue.RELANCER) {
      // EF-REV-07 : courriel à la personne concernée, après validation de la transaction.
      evenementsApplication.publishEvent(
          new Notification.JustificationDemandee(
              a.getId(),
              code(a),
              a.getPersonneIri(),
              a.getHorodatageEvenement(),
              action == ActionRevue.RELANCER));
    }
    return a;
  }

  private Alerte verifierLecture(Alerte a, Utilisateur u) {
    String code = code(a);
    if (!u.voit(code) || !PerimetreAlertes.lecture(u).admet(a.getCode())) {
      throw new IntrouvableException(introuvable(a.getId()));
    }
    ContexteJournal.etablissement(code);
    return a;
  }

  private AlerteWorkflow.Situation situation(Alerte a, Utilisateur u) {
    String etab = code(a);
    boolean concerne =
        u.personneId() != null
            && a.getPersonneIri() != null
            && u.voit(etab)
            && a.getPersonneIri().equals(personneIri(etab, u));
    return new AlerteWorkflow.Situation(
        a.getStatut(), a.getCode(), a.getPersonneIri() != null, concerne);
  }

  private String personneIri(String codeEtablissement, Utilisateur u) {
    return IriPivot.pour(proprietes.iriBase(), codeEtablissement).iri("personne", u.personneId());
  }

  private EvenementAlerte derniereDemande(Alerte a) {
    return evenements.findByAlerteIdOrderByHorodatageAscIdAsc(a.getId()).stream()
        .filter(
            e ->
                e.getType() == TypeEvenement.DEMANDE_JUSTIFICATION
                    || e.getType() == TypeEvenement.RELANCE)
        .max(
            Comparator.comparing(EvenementAlerte::getHorodatage)
                .thenComparing(EvenementAlerte::getId))
        .orElse(null);
  }

  private String code(Alerte a) {
    return etablissements
        .findById(a.getEtablissementId())
        .map(Etablissement::getCode)
        .orElseThrow();
  }

  private static TypeEvenement type(ActionRevue action) {
    return switch (action) {
      case PRENDRE_EN_CHARGE -> TypeEvenement.PRISE_EN_CHARGE;
      case DEMANDER_JUSTIFICATION -> TypeEvenement.DEMANDE_JUSTIFICATION;
      case RELANCER -> TypeEvenement.RELANCE;
      case CLORE -> TypeEvenement.CLOTURE;
      case ROUVRIR -> TypeEvenement.REOUVERTURE;
      case COMMENTER -> TypeEvenement.COMMENTAIRE;
      case ASSIGNER -> TypeEvenement.ASSIGNATION;
      case REPONDRE -> TypeEvenement.JUSTIFICATION;
    };
  }

  private static String introuvable(UUID id) {
    return "Alerte introuvable : " + id;
  }
}
