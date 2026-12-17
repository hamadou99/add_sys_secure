package sn.sentinelle.conformite;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.web.util.HtmlUtils;
import sn.sentinelle.alerte.Qualification;
import sn.sentinelle.semantique.Gravite;

/**
 * Mise en page du rapport de conformité : un document HTML autonome (feuille de style intégrée,
 * aucune ressource externe, aucun script), lisible à l'écran et imprimable en A4. Toute donnée est
 * échappée.
 */
public final class RapportConformiteHtml {

  private static final Locale FR = Locale.FRENCH;
  private static final String CSS = lireCss();
  private static final Map<Gravite, String> GLYPHE =
      Map.of(Gravite.CRITIQUE, "◆", Gravite.ELEVEE, "▲", Gravite.MOYENNE, "●", Gravite.FAIBLE, "○");
  private static final Map<Gravite, String> LIBELLE_GRAVITE =
      Map.of(
          Gravite.CRITIQUE, "Critique",
          Gravite.ELEVEE, "Élevée",
          Gravite.MOYENNE, "Moyenne",
          Gravite.FAIBLE, "Faible");
  private static final List<Gravite> ORDRE =
      List.of(Gravite.CRITIQUE, Gravite.ELEVEE, Gravite.MOYENNE, Gravite.FAIBLE);
  private static final Map<String, String> TYPES =
      Map.ofEntries(
          Map.entry("SERVICES", "Services"),
          Map.entry("CATEGORIES", "Catégories de données"),
          Map.entry("ROLES", "Rôles"),
          Map.entry("ROLES_INCOMPATIBLES", "Rôles incompatibles"),
          Map.entry("POLITIQUES", "Politiques"),
          Map.entry("SYSTEMES", "Systèmes"),
          Map.entry("PERSONNES", "Personnes"),
          Map.entry("COMPTES", "Comptes"),
          Map.entry("PATIENTS", "Patients (pseudonymes)"),
          Map.entry("RELATIONS_SOIN", "Relations de soin"),
          Map.entry("ACCES", "Accès aux dossiers"),
          Map.entry("SESSIONS", "Sessions privilégiées"),
          Map.entry("FHIR_AUDITEVENT", "Accès (FHIR AuditEvent)"));

  private RapportConformiteHtml() {}

  public static String rendre(RapportConformite r) {
    StringBuilder h = new StringBuilder(32_000);
    String periode = periode(r.debut(), r.fin());
    h.append("<!DOCTYPE html><html lang=\"fr\"><head><meta charset=\"utf-8\">")
        .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
        .append("<meta name=\"robots\" content=\"noindex\">")
        .append("<title>Rapport de conformité — ")
        .append(e(r.etablissementNom()))
        .append(" — ")
        .append(e(periode))
        .append("</title><style>")
        .append(CSS)
        .append("</style></head><body><article class=\"feuille\">");

    // Bandeau
    h.append("<header class=\"bandeau\"><div class=\"surtitre\"><span class=\"lampe\"></span>")
        .append("Sentinelle · Audit et gouvernance des accès</div>")
        .append("<h1>Rapport de conformité des accès</h1><p class=\"sous-titre\">")
        .append(e(r.etablissementNom()))
        .append(", ")
        .append(e(periode))
        .append("</p><dl class=\"meta\">");
    meta(h, "Établissement", r.etablissementCode());
    meta(h, "Périmètre", r.perimetre());
    meta(h, "Établi le", dateHeure(r.genereLe(), r));
    meta(h, "Par", r.generePar());
    h.append("</dl></header><main>");

    synthese(h, r);
    volumes(h, r);
    parCode(h, r);
    delais(h, r);
    incidents(h, r);
    integrite(h, r);
    methode(h, r);

    h.append(
            "</main><footer class=\"pied\"><span>Document confidentiel — métadonnées d'accès à des")
        .append(
            " données de santé (loi n° 2008-12). Ne pas diffuser hors des destinataires prévus.</span>")
        .append("<span>")
        .append(e(r.etablissementCode()))
        .append(" · ")
        .append(r.debut())
        .append(" → ")
        .append(r.fin())
        .append("</span></footer></article></body></html>");
    return h.toString();
  }

  private static void synthese(StringBuilder h, RapportConformite r) {
    int incidents = r.clotureesParQualification().getOrDefault(Qualification.INCIDENT_CONFIRME, 0);
    section(h, "01", "Synthèse");
    h.append("<p class=\"chapo\">Sur la période, Sentinelle a levé <strong>")
        .append(pluriel(r.nouvelles(), "alerte", "alertes"))
        .append("</strong> et l'équipe de revue en a clôturé <strong>")
        .append(nombre(r.cloturees()))
        .append("</strong>, dont <strong>")
        .append(pluriel(incidents, "incident confirmé", "incidents confirmés"))
        .append("</strong>. ")
        .append(pluriel(r.ouvertesALaFin(), "alerte restait", "alertes restaient"))
        .append(" ouverte")
        .append(r.ouvertesALaFin() > 1 ? "s" : "")
        .append(" à la fin de la période (")
        .append(nombre(r.ouvertesAuDebut()))
        .append(" au début).</p>");

    h.append("<div class=\"cartes\">");
    carte(
        h,
        "",
        "Alertes nouvelles",
        nombre(r.nouvelles()),
        "",
        r.nouvellesParGravite().getOrDefault(Gravite.CRITIQUE, 0) + " critique(s)");
    carte(
        h,
        "ok",
        "Alertes clôturées",
        nombre(r.cloturees()),
        "",
        r.clotureesParQualification().getOrDefault(Qualification.FAUX_POSITIF, 0)
            + " faux positif(s)");
    carte(
        h,
        "safran",
        "Délai médian de traitement",
        r.delaiTraitement().medianeHeures() == null
            ? "—"
            : duree(r.delaiTraitement().medianeHeures()),
        "",
        r.delaiTraitement().p90Heures() == null
            ? "aucune clôture"
            : "90 % en moins de " + duree(r.delaiTraitement().p90Heures()));
    carte(
        h,
        "alerte",
        "Incidents confirmés",
        nombre(incidents),
        "",
        incidents == 0 ? "aucun sur la période" : "détail en section 05");
    h.append("</div>");

    // Répartition des nouvelles alertes par gravité
    int total = r.nouvelles();
    h.append(
            "<div class=\"repartition\"><h3>Alertes nouvelles par gravité</h3><div class=\"barre\"")
        .append(" role=\"img\" aria-label=\"Répartition par gravité\">");
    for (Gravite g : ORDRE) {
      int n = r.nouvellesParGravite().getOrDefault(g, 0);
      if (n > 0 && total > 0) {
        h.append("<span class=\"g-")
            .append(g)
            .append("\" style=\"width:")
            .append(String.format(Locale.ROOT, "%.2f", 100.0 * n / total))
            .append("%\"></span>");
      }
    }
    h.append("</div><div class=\"legende\">");
    for (Gravite g : ORDRE) {
      h.append("<span class=\"g-")
          .append(g)
          .append("\"><span class=\"glyphe\">")
          .append(GLYPHE.get(g))
          .append("</span> ")
          .append(LIBELLE_GRAVITE.get(g))
          .append(" : <b>")
          .append(nombre(r.nouvellesParGravite().getOrDefault(g, 0)))
          .append("</b></span>");
    }
    h.append("</div></div></section>");
  }

  private static void volumes(StringBuilder h, RapportConformite r) {
    section(h, "02", "Données reçues et contrôles exécutés");
    RapportConformite.Executions x = r.executions();
    h.append("<p>")
        .append(pluriel(x.total(), "exécution de détection", "exécutions de détection"))
        .append(" sur la période : ")
        .append(nombre(x.terminees()))
        .append(" terminée")
        .append(x.terminees() > 1 ? "s" : "")
        .append(", ")
        .append(nombre(x.echecs()))
        .append(" en échec.</p>");
    if (r.volumes().isEmpty()) {
      h.append("<p class=\"vide\">Aucun fichier reçu pendant la période.</p></section>");
      return;
    }
    h.append("<table><thead><tr><th>Fichier</th><th class=\"n\">Lots</th><th class=\"n\">Lignes")
        .append(" lues</th><th class=\"n\">Lignes rejetées</th><th class=\"n\">Lots refusés</th>")
        .append("</tr></thead><tbody>");
    long lots = 0;
    long lignes = 0;
    long rejets = 0;
    long refuses = 0;
    for (RapportConformite.Volume v : r.volumes()) {
      h.append("<tr><td>").append(e(TYPES.getOrDefault(v.type(), v.type()))).append("</td>");
      n(h, v.lots());
      n(h, v.lignes());
      h.append("<td class=\"n")
          .append(v.rejets() == 0 ? " zero" : "")
          .append("\">")
          .append(nombre(v.rejets()))
          .append(
              v.lignes() > 0 && v.rejets() > 0 ? " (" + pourcent(v.rejets(), v.lignes()) + ")" : "")
          .append("</td>");
      n(h, v.refuses());
      h.append("</tr>");
      lots += v.lots();
      lignes += v.lignes();
      rejets += v.rejets();
      refuses += v.refuses();
    }
    h.append("</tbody><tfoot><tr><td>Total</td>");
    n(h, lots);
    n(h, lignes);
    n(h, rejets);
    n(h, refuses);
    h.append("</tr></tfoot></table></section>");
  }

  private static void parCode(StringBuilder h, RapportConformite r) {
    section(h, "03", "Alertes par détection");
    if (r.parCode().isEmpty()) {
      h.append(
              "<p class=\"vide\">Aucune alerte dans le périmètre jusqu'à la fin de la période.</p>")
          .append("</section>");
      return;
    }
    h.append(
            "<table class=\"detections\"><thead><tr><th>Détection</th><th>Gravité</th><th class=\"n\">Nouvelles</th>")
        .append("<th class=\"n\">Clôturées</th><th class=\"n\">Légitimes</th>")
        .append("<th class=\"n\">Faux positifs</th><th class=\"n\">Incidents</th>")
        .append("<th class=\"n\">Ouvertes à la fin</th></tr></thead><tbody>");
    int[] t = new int[6];
    for (RapportConformite.LigneCode l : r.parCode()) {
      h.append("<tr><td>")
          .append(code(l.code()))
          .append(" <span class=\"libelle-code\">")
          .append(e(l.libelle()))
          .append("</span></td><td>")
          .append(l.gravite() == null ? "" : pastille(l.gravite()))
          .append("</td>");
      int[] v = {
        l.nouvelles(),
        l.cloturees(),
        l.legitimes(),
        l.fauxPositifs(),
        l.incidents(),
        l.ouvertesALaFin()
      };
      for (int i = 0; i < v.length; i++) {
        n(h, v[i]);
        t[i] += v[i];
      }
      h.append("</tr>");
    }
    h.append("</tbody><tfoot><tr><td colspan=\"2\">Total</td>");
    for (int v : t) {
      n(h, v);
    }
    h.append("</tr></tfoot></table></section>");
  }

  private static void delais(StringBuilder h, RapportConformite r) {
    section(h, "04", "Délais et justifications");
    h.append("<div class=\"duo\"><div class=\"mesure\"><h3>Traitement des alertes</h3><dl>");
    dl(h, "Clôtures mesurées", nombre(r.delaiTraitement().n()));
    dl(h, "Délai médian", dureeOuTiret(r.delaiTraitement().medianeHeures()));
    dl(h, "90e centile", dureeOuTiret(r.delaiTraitement().p90Heures()));
    h.append("</dl></div><div class=\"mesure\"><h3>Demandes de justification</h3><dl>");
    dl(h, "Demandées", nombre(r.justificationsDemandees()));
    dl(h, "Relances", nombre(r.relances()));
    dl(h, "Réponses reçues", nombre(r.justificationsRecues()));
    dl(h, "Délai médian de réponse", dureeOuTiret(r.delaiReponse().medianeHeures()));
    h.append("</dl></div></div>")
        .append(
            "<p style=\"margin-top:10px;font-size:12px;color:var(--encre-3)\">Délai de traitement :")
        .append(
            " de la détection (ou de la dernière réouverture) à la clôture. Délai de réponse : de")
        .append(" la dernière demande à la réponse de la personne concernée.</p></section>");
  }

  private static void incidents(StringBuilder h, RapportConformite r) {
    section(h, "05", "Incidents confirmés");
    if (r.incidents().isEmpty()) {
      h.append("<p class=\"vide\">Aucune alerte n'a été qualifiée d'incident confirmé pendant la")
          .append(" période.</p></section>");
      return;
    }
    h.append("<p>Alertes clôturées avec la qualification <em>incident confirmé</em>. Les noms des")
        .append(" personnes ne figurent pas dans ce document : ils se consultent dans Sentinelle,")
        .append(" où chaque lecture est journalisée.</p>");
    for (RapportConformite.Incident i : r.incidents()) {
      h.append("<div class=\"incident\"><div class=\"entete\">")
          .append(code(i.code()))
          .append("<span class=\"titre\">")
          .append(e(i.libelle()))
          .append("</span>")
          .append(i.gravite() == null ? "" : pastille(i.gravite()))
          .append("<span class=\"quand\">Clôturé le ")
          .append(e(dateHeure(i.cloture(), r)))
          .append("</span></div><div class=\"faits\">");
      if (i.sujet() != null) {
        h.append("<span>Sujet <b>").append(e(i.sujet())).append("</b></span>");
      }
      if (i.service() != null) {
        h.append("<span>Service <b>").append(e(i.service())).append("</b></span>");
      }
      if (i.evenement() != null) {
        h.append("<span>Événement du <b>")
            .append(e(dateHeure(i.evenement(), r)))
            .append("</b></span>");
      }
      h.append("<span>Qualifié par <b>").append(e(i.cloturePar())).append("</b></span></div>");
      if (i.commentaire() != null) {
        h.append("<blockquote>").append(e(i.commentaire())).append("</blockquote>");
      }
      h.append("</div>");
    }
    h.append("</section>");
  }

  private static void integrite(StringBuilder h, RapportConformite r) {
    section(h, "06", "Traçabilité de l'outil");
    RapportConformite.Journal j = r.journal();
    h.append("<p>")
        .append(
            pluriel(
                j.entreesPeriode(),
                "action sur Sentinelle a été journalisée",
                "actions sur Sentinelle ont été journalisées"))
        .append(" pour l'établissement pendant la période (lectures, exports, transitions, dépôts,")
        .append(" notifications), dont ")
        .append(pluriel(j.refusPeriode(), "refus d'accès", "refus d'accès"))
        .append(".</p>");
    if (j.integre()) {
      h.append("<div class=\"sceau ok\"><div class=\"symbole\"><span>✓</span></div><div><strong>")
          .append("Chaîne du journal d'audit intègre</strong><span class=\"explication\">")
          .append(nombre(j.entreesVerifiees()))
          .append(" entrées recalculées le ")
          .append(e(dateHeure(r.genereLe(), r)))
          .append(" : aucune modification ni suppression détectée.</span></div></div>");
    } else {
      h.append("<div class=\"sceau ko\"><div class=\"symbole\"><span>!</span></div><div><strong>")
          .append("Rupture de la chaîne du journal d'audit</strong><span class=\"explication\">")
          .append("Première entrée altérée : n° ")
          .append(j.premiereRupture())
          .append(". Le journal a été modifié hors de l'application : à signaler au RSSI.")
          .append("</span></div></div>");
    }
    h.append("</section>");
  }

  private static void methode(StringBuilder h, RapportConformite r) {
    section(h, "07", "Méthode et visa");
    h.append("<div class=\"methode\"><p>Sentinelle contrôle après coup les accès aux données")
        .append(
            " sensibles : les journaux reçus sont convertis selon l'ontologie HealthAccessOnto,")
        .append(" puis les détections du catalogue (A01 à A08, B01 à B07) produisent des alertes")
        .append(" expliquées, traitées dans un circuit de revue.</p><p>Les compteurs sont")
        .append(
            " reconstitués à partir de l'historique horodaté de chaque alerte ; une alerte rouverte")
        .append(
            " par une nouvelle détection compte parmi les nouvelles. Bornes de la période : du ")
        .append(e(dateLongue(r.debut())))
        .append(" à 0 h au ")
        .append(e(dateLongue(r.fin())))
        .append(" à 24 h, heure de ")
        .append(e(r.fuseau().getId()))
        .append(
            ".</p><p>Minimisation : aucun nom de patient, aucun contenu clinique ; les patients")
        .append(" ne sont connus que par un pseudonyme, absent de ce rapport.</p></div>")
        .append("<div class=\"visa\"><div>Visa du délégué à la protection des données</div>")
        .append("<div>Date</div></div></section>");
  }

  // Briques

  private static void section(StringBuilder h, String num, String titre) {
    h.append("<section><h2><span class=\"num\">")
        .append(num)
        .append("</span>")
        .append(e(titre))
        .append("</h2>");
  }

  private static void meta(StringBuilder h, String cle, String valeur) {
    h.append("<div><dt>")
        .append(e(cle))
        .append("</dt><dd>")
        .append(e(valeur))
        .append("</dd></div>");
  }

  private static void carte(
      StringBuilder h,
      String classe,
      String etiquette,
      String valeur,
      String unite,
      String detail) {
    h.append("<div class=\"carte ")
        .append(classe)
        .append("\"><div class=\"etiquette\">")
        .append(e(etiquette))
        .append("</div><div class=\"valeur\">")
        .append(e(valeur))
        .append(unite.isEmpty() ? "" : "<small>" + e(unite) + "</small>")
        .append("</div><div class=\"detail\">")
        .append(e(detail))
        .append("</div></div>");
  }

  private static void dl(StringBuilder h, String cle, String valeur) {
    h.append("<dt>").append(e(cle)).append("</dt><dd>").append(e(valeur)).append("</dd>");
  }

  private static void n(StringBuilder h, long v) {
    h.append("<td class=\"n")
        .append(v == 0 ? " zero" : "")
        .append("\">")
        .append(nombre(v))
        .append("</td>");
  }

  private static String code(String code) {
    return "<span class=\"code" + (code.startsWith("B") ? " B" : "") + "\">" + e(code) + "</span>";
  }

  private static String pastille(Gravite g) {
    return "<span class=\"pastille g-"
        + g
        + "\"><span class=\"glyphe\">"
        + GLYPHE.get(g)
        + "</span>"
        + LIBELLE_GRAVITE.get(g)
        + "</span>";
  }

  static String nombre(long v) {
    return NumberFormat.getIntegerInstance(FR).format(v).replace(' ', ' ');
  }

  private static String pourcent(long partie, long tout) {
    NumberFormat f = NumberFormat.getPercentInstance(FR);
    f.setMaximumFractionDigits(1);
    return f.format((double) partie / tout).replace(' ', ' ');
  }

  private static String pluriel(long n, String un, String plusieurs) {
    return nombre(n) + " " + (n > 1 ? plusieurs : un);
  }

  /** Durée lisible : heures jusqu'à 72 h, jours au-delà. */
  static String duree(double heures) {
    NumberFormat f = NumberFormat.getNumberInstance(FR);
    f.setMaximumFractionDigits(1);
    if (heures <= 72) {
      return f.format(heures) + " h";
    }
    return f.format(heures / 24) + " j";
  }

  private static String dureeOuTiret(Double heures) {
    return heures == null ? "—" : duree(heures);
  }

  static String dateLongue(LocalDate d) {
    String jour = d.getDayOfMonth() == 1 ? "1er" : String.valueOf(d.getDayOfMonth());
    return jour + " " + d.format(DateTimeFormatter.ofPattern("MMMM yyyy", FR));
  }

  static String periode(LocalDate debut, LocalDate fin) {
    if (debut.equals(fin)) {
      return "le " + dateLongue(debut);
    }
    if (debut.getDayOfMonth() == 1 && fin.equals(debut.withDayOfMonth(debut.lengthOfMonth()))) {
      return debut.format(DateTimeFormatter.ofPattern("MMMM yyyy", FR));
    }
    return "du " + dateLongue(debut) + " au " + dateLongue(fin);
  }

  private static String dateHeure(Instant t, RapportConformite r) {
    var z = t.atZone(r.fuseau());
    return dateLongue(z.toLocalDate()) + " à " + z.format(DateTimeFormatter.ofPattern("HH'h'mm"));
  }

  private static String e(String s) {
    return s == null ? "" : HtmlUtils.htmlEscape(s, "UTF-8");
  }

  private static String lireCss() {
    try (InputStream in =
        RapportConformiteHtml.class.getResourceAsStream(
            "/sentinelle/rapport/rapport-conformite.css")) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException | NullPointerException e) {
      throw new UncheckedIOException(new IOException("Feuille du rapport introuvable", e));
    }
  }
}
