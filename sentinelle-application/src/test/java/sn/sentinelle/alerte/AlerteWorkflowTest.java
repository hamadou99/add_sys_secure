package sn.sentinelle.alerte;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static sn.sentinelle.alerte.StatutAlerte.CLOTUREE;
import static sn.sentinelle.alerte.StatutAlerte.EN_ANALYSE;
import static sn.sentinelle.alerte.StatutAlerte.JUSTIFICATION_DEMANDEE;
import static sn.sentinelle.alerte.StatutAlerte.JUSTIFICATION_RECUE;
import static sn.sentinelle.alerte.StatutAlerte.NOUVELLE;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.Utilisateur;
import sn.sentinelle.web.ConflitException;
import sn.sentinelle.web.InterditException;
import sn.sentinelle.web.InvalideException;

/**
 * L5.3 : matrice complète état × action × profil (docs/07 §3), sur des alertes des deux volets et
 * sur A05 (traitée par le DPO et le RSSI). Les attendus sont écrits ici à partir du tableau de
 * {@code docs/07}, indépendamment de {@link AlerteWorkflow}.
 */
class AlerteWorkflowTest {

  /** Profils d'utilisateur ; le professionnel est ou non la personne désignée par l'alerte. */
  enum Profil {
    DPO(Role.DPO, false),
    RSSI(Role.RSSI, false),
    ADMIN_ETABLISSEMENT(Role.ADMIN_ETABLISSEMENT, false),
    AUDITEUR(Role.AUDITEUR, false),
    ADMIN_PLATEFORME(Role.ADMIN_PLATEFORME, false),
    PROFESSIONNEL_CONCERNE(Role.PROFESSIONNEL, true),
    PROFESSIONNEL_AUTRE(Role.PROFESSIONNEL, false);

    final Role role;
    final boolean concerne;

    Profil(Role role, boolean concerne) {
      this.role = role;
      this.concerne = concerne;
    }

    Utilisateur utilisateur() {
      return new Utilisateur(name().toLowerCase(), Set.of(role), Set.of("demo"), null);
    }
  }

  private static final AlerteWorkflow.Saisie COMPLETE =
      new AlerteWorkflow.Saisie(
          "Commentaire suffisamment long.", Qualification.INCIDENT_CONFIRME, "dpo.demo");

  // --- Attendus, d'après docs/07 §3 ---------------------------------------------------------

  /** États de départ admis et état d'arrivée ({@code null} = inchangé). */
  private static Set<StatutAlerte> depuis(ActionRevue action) {
    return switch (action) {
      case PRENDRE_EN_CHARGE -> EnumSet.of(NOUVELLE);
      case CLORE -> EnumSet.of(NOUVELLE, EN_ANALYSE, JUSTIFICATION_RECUE);
      case DEMANDER_JUSTIFICATION -> EnumSet.of(EN_ANALYSE, JUSTIFICATION_RECUE);
      case REPONDRE, RELANCER -> EnumSet.of(JUSTIFICATION_DEMANDEE);
      case ROUVRIR -> EnumSet.of(CLOTUREE);
      case COMMENTER, ASSIGNER -> EnumSet.allOf(StatutAlerte.class);
    };
  }

  private static StatutAlerte vers(ActionRevue action, StatutAlerte statut) {
    return switch (action) {
      case PRENDRE_EN_CHARGE, ROUVRIR -> EN_ANALYSE;
      case CLORE -> CLOTUREE;
      case DEMANDER_JUSTIFICATION -> JUSTIFICATION_DEMANDEE;
      case REPONDRE -> JUSTIFICATION_RECUE;
      case RELANCER, COMMENTER, ASSIGNER -> statut;
    };
  }

  /** « DPO / RSSI selon le volet » : A au DPO ; B, A05 et A08 au RSSI. */
  private static boolean roleAdmis(Profil p, ActionRevue action, String code) {
    if (action == ActionRevue.REPONDRE) {
      return p == Profil.PROFESSIONNEL_CONCERNE;
    }
    boolean voletA = code.startsWith("A");
    boolean duRssi = !voletA || code.equals("A05") || code.equals("A08");
    return (p == Profil.DPO && voletA) || (p == Profil.RSSI && duRssi);
  }

  static Stream<Arguments> combinaisons() {
    List<Arguments> cas = new ArrayList<>();
    for (String code : List.of("A01", "B03", "A05")) {
      for (StatutAlerte statut : StatutAlerte.values()) {
        for (ActionRevue action : ActionRevue.values()) {
          for (Profil profil : Profil.values()) {
            cas.add(Arguments.of(code, statut, action, profil));
          }
        }
      }
    }
    return cas.stream();
  }

  @ParameterizedTest(name = "{0} {1} × {2} × {3}")
  @MethodSource("combinaisons")
  @DisplayName("Matrice état × action × rôle : statut d'arrivée, 403 ou 409")
  void matrice(String code, StatutAlerte statut, ActionRevue action, Profil profil) {
    Utilisateur u = profil.utilisateur();
    AlerteWorkflow.Situation s = new AlerteWorkflow.Situation(statut, code, true, profil.concerne);

    if (!roleAdmis(profil, action, code)) {
      assertThatThrownBy(() -> AlerteWorkflow.verifier(u, action, s, COMPLETE))
          .isInstanceOf(InterditException.class);
      assertThat(AlerteWorkflow.actionsPossibles(u, s)).doesNotContain(action);
    } else if (!depuis(action).contains(statut)) {
      assertThatThrownBy(() -> AlerteWorkflow.verifier(u, action, s, COMPLETE))
          .isInstanceOf(ConflitException.class);
      assertThat(AlerteWorkflow.actionsPossibles(u, s)).doesNotContain(action);
    } else {
      assertThat(AlerteWorkflow.verifier(u, action, s, COMPLETE)).isEqualTo(vers(action, statut));
      assertThat(AlerteWorkflow.actionsPossibles(u, s)).contains(action);
    }
  }

  @Test
  @DisplayName("Demande de justification impossible sans personne : 409")
  void justificationSansPersonne() {
    Utilisateur dpo = Profil.DPO.utilisateur();
    AlerteWorkflow.Situation s = new AlerteWorkflow.Situation(EN_ANALYSE, "A02", false, false);
    assertThatThrownBy(
            () -> AlerteWorkflow.verifier(dpo, ActionRevue.DEMANDER_JUSTIFICATION, s, COMPLETE))
        .isInstanceOf(ConflitException.class)
        .hasMessageContaining("aucune personne");
    assertThat(AlerteWorkflow.actionsPossibles(dpo, s))
        .containsExactlyInAnyOrder(ActionRevue.CLORE, ActionRevue.COMMENTER, ActionRevue.ASSIGNER);
  }

  @Test
  @DisplayName("Données obligatoires : qualification, commentaire d'incident, motif, assigné : 422")
  void donneesObligatoires() {
    Utilisateur dpo = Profil.DPO.utilisateur();
    AlerteWorkflow.Situation analyse = new AlerteWorkflow.Situation(EN_ANALYSE, "A01", true, false);
    AlerteWorkflow.Situation close = new AlerteWorkflow.Situation(CLOTUREE, "A01", true, false);
    assertThatThrownBy(
            () ->
                AlerteWorkflow.verifier(
                    dpo, ActionRevue.CLORE, analyse, new AlerteWorkflow.Saisie("x", null, null)))
        .isInstanceOf(InvalideException.class);
    assertThatThrownBy(
            () ->
                AlerteWorkflow.verifier(
                    dpo,
                    ActionRevue.CLORE,
                    analyse,
                    new AlerteWorkflow.Saisie(" ", Qualification.INCIDENT_CONFIRME, null)))
        .isInstanceOf(InvalideException.class);
    assertThat(
            AlerteWorkflow.verifier(
                dpo,
                ActionRevue.CLORE,
                analyse,
                new AlerteWorkflow.Saisie(null, Qualification.FAUX_POSITIF, null)))
        .isEqualTo(CLOTUREE);
    assertThatThrownBy(
            () ->
                AlerteWorkflow.verifier(
                    dpo, ActionRevue.ROUVRIR, close, AlerteWorkflow.Saisie.VIDE))
        .isInstanceOf(InvalideException.class);
    assertThatThrownBy(
            () ->
                AlerteWorkflow.verifier(
                    dpo, ActionRevue.COMMENTER, analyse, AlerteWorkflow.Saisie.VIDE))
        .isInstanceOf(InvalideException.class);
    assertThatThrownBy(
            () ->
                AlerteWorkflow.verifier(
                    dpo, ActionRevue.ASSIGNER, analyse, AlerteWorkflow.Saisie.VIDE))
        .isInstanceOf(InvalideException.class);
    assertThat(
            AlerteWorkflow.verifier(
                dpo,
                ActionRevue.PRENDRE_EN_CHARGE,
                new AlerteWorkflow.Situation(NOUVELLE, "A01", true, false),
                AlerteWorkflow.Saisie.VIDE))
        .isEqualTo(EN_ANALYSE);
  }

  @Test
  @DisplayName(
      "Rôle vérifié avant l'état : un auditeur reçoit 403 même sur une transition invalide")
  void roleAvantEtat() {
    AlerteWorkflow.Situation close = new AlerteWorkflow.Situation(CLOTUREE, "A01", true, false);
    assertThatThrownBy(
            () ->
                AlerteWorkflow.verifier(
                    Profil.AUDITEUR.utilisateur(), ActionRevue.PRENDRE_EN_CHARGE, close, COMPLETE))
        .isInstanceOf(InterditException.class);
  }

  @Test
  @DisplayName("Un DPO qui est aussi RSSI traite les deux volets")
  void rolesCumules() {
    Utilisateur deux = new Utilisateur("double", Set.of(Role.DPO, Role.RSSI), Set.of("demo"), null);
    assertThat(AlerteWorkflow.traitant(deux, "A01")).isTrue();
    assertThat(AlerteWorkflow.traitant(deux, "B07")).isTrue();
    assertThat(AlerteWorkflow.traitant(Profil.RSSI.utilisateur(), "A08")).isTrue();
    assertThat(AlerteWorkflow.traitant(Profil.RSSI.utilisateur(), "A01")).isFalse();
  }
}
