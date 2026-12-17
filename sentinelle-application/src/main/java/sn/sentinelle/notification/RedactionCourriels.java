package sn.sentinelle.notification;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.web.util.HtmlUtils;

/**
 * Textes des courriels (L7.1). Minimisation (docs/07 §1) : ni patient, ni catégorie de données, ni
 * nom de personne, ni commentaire de l'analyste ; un lien vers Sentinelle, où l'accès est
 * authentifié et journalisé.
 */
final class RedactionCourriels {

  /** Nombre de liens au plus dans un courriel d'alertes critiques. */
  static final int LIENS_MAX = 20;

  private static final DateTimeFormatter DATE =
      DateTimeFormatter.ofPattern("d MMMM yyyy 'à' HH'h'mm", Locale.FRENCH);

  private final String urlInterface;

  RedactionCourriels(String urlInterface) {
    this.urlInterface = urlInterface;
  }

  Courriel justification(
      String nomEtablissement, ZoneId fuseau, Instant horodatageEvenement, boolean relance) {
    String sujet =
        relance
            ? "[Sentinelle] Relance : une justification vous est toujours demandée"
            : "[Sentinelle] Une justification vous est demandée";
    String quand =
        horodatageEvenement == null
            ? "un accès enregistré à votre nom"
            : "un accès enregistré à votre nom le "
                + DATE.format(horodatageEvenement.atZone(fuseau));
    String lien = urlInterface + "/mes-alertes";
    String introduction =
        (relance ? "Nous n'avons pas encore reçu votre réponse. " : "")
            + "Le service chargé du contrôle des accès de "
            + nomEtablissement
            + " vous demande de justifier "
            + quand
            + ".";
    String consigne = "Répondez depuis Sentinelle, rubrique « Mes alertes » :";
    String texte = "Bonjour,\n\n" + introduction + "\n\n" + consigne + "\n" + lien + "\n\n" + PIED;
    String html =
        gabarit(
            relance ? "Relance" : "Justification demandée",
            relance ? "Votre réponse est attendue" : "Une justification vous est demandée",
            "<p>Bonjour,</p><p>"
                + h(introduction)
                + "</p><p>"
                + h(consigne)
                + "</p>"
                + bouton(lien, "Ouvrir « Mes alertes »"));
    return new Courriel(sujet, texte, html);
  }

  Courriel alertesCritiques(String nomEtablissement, String code, String libelle, List<UUID> ids) {
    int n = ids.size();
    String titre =
        n == 1 ? "Nouvelle alerte critique " + code : n + " nouvelles alertes critiques " + code;
    String sujet = "[Sentinelle] " + titre + " — " + nomEtablissement;
    String constat =
        "La détection "
            + code
            + " (« "
            + libelle
            + " ») a "
            + (n == 1 ? "levé une alerte" : "levé " + n + " alertes")
            + " de gravité CRITIQUE à "
            + nomEtablissement
            + ".";
    List<String> liens =
        ids.stream().limit(LIENS_MAX).map(id -> urlInterface + "/alertes/" + id).toList();
    String reste =
        n > LIENS_MAX
            ? "… et "
                + (n - LIENS_MAX)
                + " autres : "
                + urlInterface
                + "/alertes?code="
                + code
                + "&gravite=CRITIQUE"
            : null;
    StringBuilder texte =
        new StringBuilder("Bonjour,\n\n").append(constat).append("\n\nÀ examiner :\n");
    liens.forEach(l -> texte.append("- ").append(l).append('\n'));
    if (reste != null) {
      texte.append(reste).append('\n');
    }
    texte.append('\n').append(PIED);
    StringBuilder liste = new StringBuilder("<ul style=\"padding-left:18px;margin:0 0 16px\">");
    for (int i = 0; i < liens.size(); i++) {
      liste
          .append("<li style=\"margin:4px 0\"><a style=\"color:#1f4e79\" href=\"")
          .append(h(liens.get(i)))
          .append("\">Alerte ")
          .append(h(code))
          .append(" n° ")
          .append(i + 1)
          .append("</a></li>");
    }
    liste.append("</ul>");
    String html =
        gabarit(
            "Gravité critique",
            titre,
            "<p>Bonjour,</p><p>"
                + h(constat)
                + "</p>"
                + liste
                + (reste == null ? "" : "<p>" + h(reste) + "</p>")
                + bouton(urlInterface + "/alertes?gravite=CRITIQUE", "Ouvrir les alertes"));
    return new Courriel(sujet, texte.toString(), html);
  }

  private static final String PIED =
      "Pour protéger les personnes concernées, ce message ne contient aucun détail sur l'accès.\n"
          + "Sentinelle — message automatique, merci de ne pas y répondre.";

  private static String gabarit(String surtitre, String titre, String corps) {
    return "<!DOCTYPE html><html lang=\"fr\"><head><meta charset=\"utf-8\"><title>"
        + h(titre)
        + "</title></head>"
        + "<body style=\"margin:0;padding:24px;background:#f4f1ea;"
        + "font-family:Helvetica,Arial,sans-serif;color:#1c1b19\">"
        + "<table role=\"presentation\" width=\"100%\" style=\"max-width:560px;margin:0 auto;"
        + "background:#fffdf8;border:1px solid #e2dccf;border-radius:10px\">"
        + "<tr><td style=\"padding:20px 28px;border-bottom:3px solid #1f4e79\">"
        + "<div style=\"font-size:12px;letter-spacing:.12em;text-transform:uppercase;"
        + "color:#6b6458\">Sentinelle · "
        + h(surtitre)
        + "</div><div style=\"font-family:Georgia,serif;font-size:22px;margin-top:6px\">"
        + h(titre)
        + "</div></td></tr><tr><td style=\"padding:20px 28px;font-size:15px;line-height:1.55\">"
        + corps
        + "</td></tr><tr><td style=\"padding:14px 28px;border-top:1px solid #e2dccf;"
        + "font-size:12px;color:#6b6458;line-height:1.5\">"
        + h(PIED).replace("\n", "<br>")
        + "</td></tr></table></body></html>";
  }

  private static String bouton(String lien, String libelle) {
    return "<p style=\"margin:20px 0 4px\"><a href=\""
        + h(lien)
        + "\" style=\"display:inline-block;background:#1f4e79;color:#ffffff;"
        + "text-decoration:none;padding:10px 18px;border-radius:6px;font-weight:bold\">"
        + h(libelle)
        + "</a></p>";
  }

  private static String h(String texte) {
    return HtmlUtils.htmlEscape(texte, "UTF-8");
  }
}
