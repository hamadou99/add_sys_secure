package sn.sentinelle.alerte;

import static sn.sentinelle.alerte.StatutAlerte.CLOTUREE;
import static sn.sentinelle.alerte.StatutAlerte.EN_ANALYSE;
import static sn.sentinelle.alerte.StatutAlerte.JUSTIFICATION_DEMANDEE;
import static sn.sentinelle.alerte.StatutAlerte.JUSTIFICATION_RECUE;
import static sn.sentinelle.alerte.StatutAlerte.NOUVELLE;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import sn.sentinelle.securite.PerimetreAlertes;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.Utilisateur;
import sn.sentinelle.web.ConflitException;
import sn.sentinelle.web.InterditException;
import sn.sentinelle.web.InvalideException;

/**
 * Machine à états du circuit de revue (L5.3, docs/03 §5, docs/07 §3).
 *
 * <table>
 *   <caption>Transitions</caption>
 *   <tr><th>Depuis</th><th>Action</th><th>Vers</th><th>Qui</th></tr>
 *   <tr><td>NOUVELLE</td><td>prendre en charge</td><td>EN_ANALYSE</td><td>traitant</td></tr>
 *   <tr><td>NOUVELLE, EN_ANALYSE, JUSTIFICATION_RECUE</td><td>clore</td><td>CLOTUREE</td>
 *       <td>traitant</td></tr>
 *   <tr><td>EN_ANALYSE, JUSTIFICATION_RECUE</td><td>demander une justification</td>
 *       <td>JUSTIFICATION_DEMANDEE</td><td>traitant, alerte avec une personne</td></tr>
 *   <tr><td>JUSTIFICATION_DEMANDEE</td><td>répondre</td><td>JUSTIFICATION_RECUE</td>
 *       <td>personne concernée</td></tr>
 *   <tr><td>JUSTIFICATION_DEMANDEE</td><td>relancer</td><td>inchangé</td><td>traitant</td></tr>
 *   <tr><td>CLOTUREE</td><td>rouvrir</td><td>EN_ANALYSE</td><td>traitant</td></tr>
 *   <tr><td>tout état</td><td>commenter, assigner</td><td>inchangé</td><td>traitant</td></tr>
 * </table>
 *
 * Le « traitant » est un {@code DPO} ou un {@code RSSI} dont le périmètre de traitement contient le
 * code de l'alerte ({@link PerimetreAlertes#du}). Les contrôles se font dans cet ordre : rôle
 * ({@code 403}), état ({@code 409}), données ({@code 422}).
 */
public final class AlerteWorkflow {

  private record Transition(Set<StatutAlerte> depuis, StatutAlerte vers, boolean parTraitant) {}

  private static final Set<StatutAlerte> TOUS = EnumSet.allOf(StatutAlerte.class);

  private static final Map<ActionRevue, Transition> TRANSITIONS =
      Map.of(
          ActionRevue.PRENDRE_EN_CHARGE, new Transition(EnumSet.of(NOUVELLE), EN_ANALYSE, true),
          ActionRevue.CLORE,
              new Transition(EnumSet.of(NOUVELLE, EN_ANALYSE, JUSTIFICATION_RECUE), CLOTUREE, true),
          ActionRevue.DEMANDER_JUSTIFICATION,
              new Transition(
                  EnumSet.of(EN_ANALYSE, JUSTIFICATION_RECUE), JUSTIFICATION_DEMANDEE, true),
          ActionRevue.REPONDRE,
              new Transition(EnumSet.of(JUSTIFICATION_DEMANDEE), JUSTIFICATION_RECUE, false),
          ActionRevue.RELANCER, new Transition(EnumSet.of(JUSTIFICATION_DEMANDEE), null, true),
          ActionRevue.ROUVRIR, new Transition(EnumSet.of(CLOTUREE), EN_ANALYSE, true),
          ActionRevue.COMMENTER, new Transition(TOUS, null, true),
          ActionRevue.ASSIGNER, new Transition(TOUS, null, true));

  /**
   * Ce que la machine doit savoir de l'alerte et de l'utilisateur.
   *
   * @param statut statut actuel
   * @param code code de la détection
   * @param aUnePersonne l'alerte désigne une personne (condition d'une demande de justification)
   * @param concerne l'utilisateur est la personne désignée par l'alerte
   */
  public record Situation(
      StatutAlerte statut, String code, boolean aUnePersonne, boolean concerne) {}

  /** Données accompagnant une action. */
  public record Saisie(String commentaire, Qualification qualification, String assignee) {

    public static final Saisie VIDE = new Saisie(null, null, null);
  }

  private AlerteWorkflow() {}

  /**
   * Vrai si l'utilisateur est {@code DPO} ou {@code RSSI} et que le code est dans son périmètre.
   */
  public static boolean traitant(Utilisateur u, String code) {
    return (u.a(Role.DPO) && PerimetreAlertes.du(Role.DPO).admet(code))
        || (u.a(Role.RSSI) && PerimetreAlertes.du(Role.RSSI).admet(code));
  }

  /** Actions que l'utilisateur peut appliquer maintenant (rôle et état), triées. */
  public static Set<ActionRevue> actionsPossibles(Utilisateur u, Situation s) {
    Set<ActionRevue> actions = EnumSet.noneOf(ActionRevue.class);
    for (ActionRevue action : ActionRevue.values()) {
      if (autorise(u, action, s) && possible(action, s)) {
        actions.add(action);
      }
    }
    return actions;
  }

  /**
   * Vérifie qu'une action est permise et renvoie le statut d'arrivée.
   *
   * @throws InterditException rôle insuffisant
   * @throws ConflitException transition invalide depuis l'état actuel
   * @throws InvalideException donnée obligatoire manquante
   */
  public static StatutAlerte verifier(
      Utilisateur u, ActionRevue action, Situation s, Saisie saisie) {
    verifierRole(u, action, s);
    if (!possible(action, s)) {
      throw new ConflitException(
          action == ActionRevue.DEMANDER_JUSTIFICATION
                  && TRANSITIONS.get(action).depuis().contains(s.statut())
              ? "Cette alerte ne désigne aucune personne : impossible de demander une justification."
              : "Action « " + action + " » impossible depuis l'état " + s.statut() + ".");
    }
    verifierSaisie(action, saisie);
    Transition t = TRANSITIONS.get(action);
    return t.vers() == null ? s.statut() : t.vers();
  }

  /**
   * @throws InterditException si le rôle de l'utilisateur ne permet pas l'action sur cette alerte
   */
  public static void verifierRole(Utilisateur u, ActionRevue action, Situation s) {
    if (!autorise(u, action, s)) {
      throw new InterditException(
          action == ActionRevue.REPONDRE
              ? "Seule la personne concernée peut répondre à cette demande de justification."
              : "Seul le DPO ou le RSSI chargé de cette alerte peut appliquer cette action.");
    }
  }

  private static boolean autorise(Utilisateur u, ActionRevue action, Situation s) {
    return TRANSITIONS.get(action).parTraitant()
        ? traitant(u, s.code())
        : u.a(Role.PROFESSIONNEL) && s.concerne();
  }

  private static boolean possible(ActionRevue action, Situation s) {
    return TRANSITIONS.get(action).depuis().contains(s.statut())
        && (action != ActionRevue.DEMANDER_JUSTIFICATION || s.aUnePersonne());
  }

  private static void verifierSaisie(ActionRevue action, Saisie saisie) {
    boolean commentaire = saisie.commentaire() != null && !saisie.commentaire().isBlank();
    switch (action) {
      case CLORE -> {
        if (saisie.qualification() == null) {
          throw new InvalideException(
              "La clôture exige une qualification : LEGITIME, FAUX_POSITIF ou INCIDENT_CONFIRME.");
        }
        if (saisie.qualification() == Qualification.INCIDENT_CONFIRME && !commentaire) {
          throw new InvalideException("Un incident confirmé exige un commentaire.");
        }
      }
      case ROUVRIR -> {
        if (!commentaire) {
          throw new InvalideException("La réouverture exige un motif (commentaire).");
        }
      }
      case COMMENTER -> {
        if (!commentaire) {
          throw new InvalideException("Le commentaire est vide.");
        }
      }
      case REPONDRE -> {
        if (!commentaire) {
          throw new InvalideException("La justification est vide.");
        }
      }
      case ASSIGNER -> {
        if (saisie.assignee() == null || saisie.assignee().isBlank()) {
          throw new InvalideException("Indiquez l'utilisateur à qui assigner l'alerte.");
        }
      }
      default -> {
        // Pas de donnée obligatoire.
      }
    }
  }
}
