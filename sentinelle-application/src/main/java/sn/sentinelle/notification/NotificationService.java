package sn.sentinelle.notification;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import sn.sentinelle.config.AsyncConfiguration;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementRepository;
import sn.sentinelle.ingestion.IriPivot;
import sn.sentinelle.journal.JournalAuditService;
import sn.sentinelle.journal.ResultatJournal;
import sn.sentinelle.securite.PerimetreAlertes;
import sn.sentinelle.securite.Role;

/**
 * Notifications par courriel (EF-REV-07, L7.1) : demande de justification et relance à la personne
 * concernée, alertes CRITIQUES à l'analyste assigné (sinon aux DPO ou RSSI de l'établissement qui
 * traitent ce code). Le courriel part après la validation de la transaction, sur un fil dédié : un
 * serveur SMTP lent ou absent ne bloque ni ne fait échouer la revue ou l'exécution.
 *
 * <p>Chaque envoi est écrit dans le journal d'audit de l'outil (action {@code NOTIFICATION}), avec
 * le nombre de destinataires mais pas leurs adresses. Sans {@code spring.mail.host}, rien n'est
 * envoyé ni journalisé.
 */
@Service
public class NotificationService {

  public static final String ACTION = "NOTIFICATION";
  static final String AUTEUR = "sentinelle";

  private static final Logger LOG = LoggerFactory.getLogger(NotificationService.class);

  private final ObjectProvider<JavaMailSender> courrier;
  private final Annuaire annuaire;
  private final EtablissementRepository etablissements;
  private final JournalAuditService journal;
  private final SentinelleProperties proprietes;
  private final RedactionCourriels redaction;
  private final boolean actif;

  public NotificationService(
      @Value("${spring.mail.host:}") String hoteSmtp,
      ObjectProvider<JavaMailSender> courrier,
      Annuaire annuaire,
      EtablissementRepository etablissements,
      JournalAuditService journal,
      SentinelleProperties proprietes) {
    this.courrier = courrier;
    this.annuaire = annuaire;
    this.etablissements = etablissements;
    this.journal = journal;
    this.proprietes = proprietes;
    this.redaction = new RedactionCourriels(proprietes.notifications().urlInterface());
    this.actif = !hoteSmtp.isBlank();
    if (!actif) {
      LOG.info("E-mail notifications disabled (SPRING_MAIL_HOST not set)");
    }
  }

  /** Point d'entrée : appelé après la validation de la transaction qui a publié l'événement. */
  @Async(AsyncConfiguration.POOL_NOTIFICATION)
  @TransactionalEventListener(fallbackExecution = true)
  public void surNotification(Notification notification) {
    JavaMailSender envoyeur = actif ? courrier.getIfAvailable() : null;
    if (envoyeur == null) {
      LOG.debug("Mail disabled (no spring.mail.host): notification skipped");
      return;
    }
    Etablissement etab = etablissements.findByCode(notification.etablissement()).orElse(null);
    if (etab == null) {
      return;
    }
    switch (notification) {
      case Notification.JustificationDemandee j -> justification(envoyeur, etab, j);
      case Notification.AlertesCritiques c -> critiques(envoyeur, etab, c);
    }
  }

  private void justification(
      JavaMailSender envoyeur, Etablissement etab, Notification.JustificationDemandee j) {
    String ressource =
        (j.relance() ? "RELANCE" : "DEMANDE_JUSTIFICATION") + " alerte/" + j.alerteId();
    List<String> destinataires;
    try {
      String prefixe = IriPivot.pour(proprietes.iriBase(), etab.getCode()).prefixe("personne");
      if (j.personneIri() == null || !j.personneIri().startsWith(prefixe)) {
        destinataires = List.of();
      } else {
        String personneId = IriPivot.decoder(j.personneIri().substring(prefixe.length()));
        destinataires = annuaire.personne(etab.getCode(), personneId);
      }
    } catch (RuntimeException e) {
      echec(etab, ressource, "annuaire", e);
      return;
    }
    Courriel c =
        redaction.justification(etab.getNom(), fuseau(etab), j.horodatageEvenement(), j.relance());
    envoyer(envoyeur, etab, ressource, destinataires, c);
  }

  private void critiques(
      JavaMailSender envoyeur, Etablissement etab, Notification.AlertesCritiques n) {
    // Un courriel par destinataire, avec les alertes qui le concernent.
    Map<String, List<UUID>> parDestinataire = new LinkedHashMap<>();
    try {
      List<String> referents = null;
      for (Notification.AlerteAssignee a : n.alertes()) {
        List<String> adresses;
        if (a.assigneeA() != null) {
          adresses = annuaire.utilisateur(etab.getCode(), a.assigneeA());
        } else {
          if (referents == null) {
            referents = referents(etab.getCode(), n.code());
          }
          adresses = referents;
        }
        adresses.forEach(
            ad -> parDestinataire.computeIfAbsent(ad, k -> new ArrayList<>()).add(a.id()));
      }
    } catch (RuntimeException e) {
      echec(etab, "ALERTES_CRITIQUES " + n.code(), "annuaire", e);
      return;
    }
    String ressource = "ALERTES_CRITIQUES " + n.code() + " ×" + n.alertes().size();
    if (parDestinataire.isEmpty()) {
      envoyer(envoyeur, etab, ressource, List.of(), null);
      return;
    }
    // Regroupe les destinataires qui reçoivent exactement les mêmes alertes.
    Map<List<UUID>, List<String>> groupes = new LinkedHashMap<>();
    parDestinataire.forEach(
        (ad, ids) -> groupes.computeIfAbsent(ids, k -> new ArrayList<>()).add(ad));
    groupes.forEach(
        (ids, adresses) ->
            envoyer(
                envoyeur,
                etab,
                ressource,
                adresses,
                redaction.alertesCritiques(etab.getNom(), n.code(), n.libelle(), ids)));
  }

  /** Utilisateurs dont le rôle traite ce code (docs/07 §2 : DPO pour A, RSSI pour B, A05, A08). */
  private List<String> referents(String etab, String code) {
    Set<String> adresses = new LinkedHashSet<>();
    for (Role role : List.of(Role.DPO, Role.RSSI)) {
      if (PerimetreAlertes.du(role).admet(code)) {
        adresses.addAll(annuaire.role(etab, role));
      }
    }
    return List.copyOf(adresses);
  }

  private void envoyer(
      JavaMailSender envoyeur,
      Etablissement etab,
      String ressource,
      List<String> destinataires,
      Courriel courriel) {
    if (destinataires.isEmpty()) {
      LOG.warn(
          "Notification {} for {}: no recipient with an e-mail address", ressource, etab.getCode());
      journaliser(etab, ressource + " : aucun destinataire", ResultatJournal.ERREUR);
      return;
    }
    int envoyes = 0;
    for (String destinataire : destinataires) {
      try {
        MimeMessage message = envoyeur.createMimeMessage();
        MimeMessageHelper aide = new MimeMessageHelper(message, true, "UTF-8");
        aide.setFrom(proprietes.notifications().expediteur());
        aide.setTo(destinataire);
        aide.setSubject(courriel.sujet());
        aide.setText(courriel.texte(), courriel.html());
        envoyeur.send(message);
        envoyes++;
      } catch (MessagingException | MailException e) {
        LOG.warn("Notification {} for {} failed: {}", ressource, etab.getCode(), e.getMessage());
      }
    }
    journaliser(
        etab,
        ressource + " : " + envoyes + "/" + destinataires.size() + " envoyé(s)",
        envoyes == destinataires.size() ? ResultatJournal.SUCCES : ResultatJournal.ERREUR);
  }

  private void echec(Etablissement etab, String ressource, String etape, RuntimeException e) {
    LOG.warn(
        "Notification {} for {} failed ({}): {}", ressource, etab.getCode(), etape, e.getMessage());
    journaliser(etab, ressource + " : échec " + etape, ResultatJournal.ERREUR);
  }

  private void journaliser(Etablissement etab, String ressource, ResultatJournal resultat) {
    try {
      journal.ecrire(AUTEUR, etab.getCode(), ACTION, ressource, null, resultat);
    } catch (RuntimeException e) {
      LOG.error("Audit log write failed for notification {}", ressource, e);
    }
  }

  private static ZoneId fuseau(Etablissement etab) {
    try {
      return ZoneId.of(etab.getFuseau());
    } catch (RuntimeException e) {
      return ZoneId.of("Africa/Dakar");
    }
  }
}
