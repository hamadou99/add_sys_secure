package sn.sentinelle.securite;

import static sn.sentinelle.securite.Role.ADMIN_ETABLISSEMENT;
import static sn.sentinelle.securite.Role.ADMIN_PLATEFORME;
import static sn.sentinelle.securite.Role.AUDITEUR;
import static sn.sentinelle.securite.Role.DPO;
import static sn.sentinelle.securite.Role.PROFESSIONNEL;
import static sn.sentinelle.securite.Role.RSSI;

import java.util.List;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * Qui peut appeler quelle route (docs/07 §2), appliqué par la chaîne de sécurité avant tout
 * contrôleur. Une route qui contient {@code {etab}} exige en plus que l'établissement figure dans
 * le jeton ({@link EtablissementAccessGuard}). Toute route absente de cette table est refusée.
 *
 * <p>Le filtrage fin (quelles alertes un rôle voit, quelles transitions il applique) est fait par
 * {@code PerimetreAlertes} et {@code AlerteWorkflow}.
 */
public final class MatriceAcces {

  /** Une ligne de la matrice : méthode, motif de chemin, rôles admis. */
  public record Regle(HttpMethod methode, String motif, List<Role> roles) {

    public boolean parEtablissement() {
      return motif.contains("{" + EtablissementAccessGuard.VARIABLE + "}");
    }
  }

  private static final String API = "/api/v1";
  private static final String ETAB = API + "/etablissements/{etab}";

  /** Toutes les routes de {@code api/openapi.yaml}. */
  public static final List<Regle> REGLES =
      List.of(
          // Établissements (EF-ADM-01) : la liste est filtrée par le service.
          regle(HttpMethod.GET, API + "/etablissements", Role.values()),
          regle(HttpMethod.POST, API + "/etablissements", ADMIN_PLATEFORME),
          // Ingestion et exécutions : l'administrateur d'établissement agit, l'auditeur lit.
          regle(HttpMethod.GET, ETAB + "/lots", ADMIN_ETABLISSEMENT, AUDITEUR),
          regle(HttpMethod.POST, ETAB + "/lots", ADMIN_ETABLISSEMENT),
          regle(HttpMethod.GET, ETAB + "/lots/{lotId}", ADMIN_ETABLISSEMENT, AUDITEUR),
          regle(HttpMethod.GET, ETAB + "/executions", ADMIN_ETABLISSEMENT, AUDITEUR),
          regle(HttpMethod.POST, ETAB + "/executions", ADMIN_ETABLISSEMENT),
          regle(HttpMethod.GET, ETAB + "/executions/{executionId}", ADMIN_ETABLISSEMENT, AUDITEUR),
          // Catalogue : lisible par ceux qui lisent des alertes, paramétré par l'administrateur.
          regle(HttpMethod.GET, ETAB + "/regles", ADMIN_ETABLISSEMENT, AUDITEUR, DPO, RSSI),
          regle(HttpMethod.PUT, ETAB + "/regles/{code}", ADMIN_ETABLISSEMENT),
          // Alertes : le périmètre de chaque rôle est appliqué dans la requête (L5.2).
          regle(HttpMethod.GET, ETAB + "/alertes", ADMIN_ETABLISSEMENT, AUDITEUR, DPO, RSSI),
          regle(HttpMethod.GET, ETAB + "/alertes/export", ADMIN_ETABLISSEMENT, AUDITEUR, DPO, RSSI),
          regle(
              HttpMethod.GET,
              API + "/alertes/{alerteId}",
              ADMIN_ETABLISSEMENT,
              AUDITEUR,
              DPO,
              RSSI),
          regle(HttpMethod.POST, API + "/alertes/{alerteId}/transitions", DPO, RSSI),
          regle(HttpMethod.GET, API + "/moi/alertes", PROFESSIONNEL),
          regle(HttpMethod.POST, API + "/moi/alertes/{alerteId}/justification", PROFESSIONNEL),
          // Consultations : C01 et C05 au DPO, C02 à C04 au DPO et au RSSI ; l'auditeur lit tout.
          regle(
              HttpMethod.GET, ETAB + "/tableau-de-bord", ADMIN_ETABLISSEMENT, AUDITEUR, DPO, RSSI),
          regle(HttpMethod.GET, ETAB + "/consultations/equipe-soin", AUDITEUR, DPO),
          regle(HttpMethod.GET, ETAB + "/consultations/politiques", AUDITEUR, DPO, RSSI),
          regle(HttpMethod.GET, ETAB + "/consultations/acces-refuses", AUDITEUR, DPO, RSSI),
          regle(HttpMethod.GET, ETAB + "/consultations/statistiques", AUDITEUR, DPO, RSSI),
          regle(HttpMethod.GET, ETAB + "/consultations/piste-audit", AUDITEUR, DPO),
          // Rapport de conformité (L7.2) : DPO (docs/07 §2), RSSI et auditeur, chacun sur son
          // périmètre d'alertes.
          regle(HttpMethod.GET, ETAB + "/rapport-conformite", AUDITEUR, DPO, RSSI),
          // Purge selon la durée de conservation (L7.4).
          regle(HttpMethod.POST, ETAB + "/purges", ADMIN_ETABLISSEMENT),
          // Journal d'audit de l'outil (EF-ADM-03) : limité par le service aux établissements du
          // jeton ; la vérification ne renvoie que l'état de la chaîne.
          regle(HttpMethod.GET, API + "/journal-audit", ADMIN_ETABLISSEMENT, AUDITEUR),
          regle(
              HttpMethod.GET,
              API + "/journal-audit/verification",
              ADMIN_PLATEFORME,
              ADMIN_ETABLISSEMENT,
              AUDITEUR));

  private MatriceAcces() {}

  private static Regle regle(HttpMethod methode, String motif, Role... roles) {
    return new Regle(methode, motif, List.of(roles));
  }

  static void appliquer(
      AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry a,
      EtablissementAccessGuard guard) {
    PathPatternRequestMatcher.Builder chemins = PathPatternRequestMatcher.withDefaults();
    for (Regle r : REGLES) {
      AuthorizationManager<RequestAuthorizationContext> roles =
          AuthorityAuthorizationManager.hasAnyRole(
              r.roles().stream().map(Role::name).toArray(String[]::new));
      a.requestMatchers(chemins.matcher(r.methode(), r.motif()))
          .access(r.parEtablissement() ? AuthorizationManagers.allOf(guard, roles) : roles);
    }
  }

  /** Rôles admis sur une route de la matrice (pour les tests et la documentation). */
  public static List<Role> roles(HttpMethod methode, String motif) {
    return REGLES.stream()
        .filter(r -> r.methode().equals(methode) && r.motif().equals(motif))
        .findFirst()
        .map(Regle::roles)
        .orElse(List.of());
  }
}
