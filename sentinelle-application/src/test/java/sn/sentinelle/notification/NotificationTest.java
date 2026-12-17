package sn.sentinelle.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import sn.sentinelle.IntegrationTest;
import sn.sentinelle.JeuEchantillon;
import sn.sentinelle.alerte.Alerte;
import sn.sentinelle.alerte.AlerteRepository;
import sn.sentinelle.alerte.Constat;
import sn.sentinelle.alerte.TypeSujet;
import sn.sentinelle.config.SentinelleProperties;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.ingestion.IriPivot;
import sn.sentinelle.journal.JournalAuditService;
import sn.sentinelle.securite.Jetons;
import sn.sentinelle.securite.Role;
import sn.sentinelle.securite.WithMockJwt;
import sn.sentinelle.semantique.Gravite;

/**
 * L7.1 : courriels envoyés à un vrai serveur SMTP (GreenMail) après une demande de justification,
 * une relance et une exécution qui lève des alertes CRITIQUES ; chaque envoi est journalisé. Les
 * adresses viennent d'un annuaire de test (l'annuaire Keycloak est testé par {@code
 * AnnuaireKeycloakTest}).
 */
@Import(NotificationTest.AnnuaireDeTest.class)
@WithMockJwt(
    roles = {Role.ADMIN_PLATEFORME, Role.ADMIN_ETABLISSEMENT},
    etablissements = {"notif-justif", "notif-vide", "notif-crit"})
class NotificationTest extends IntegrationTest {

  static final GreenMail SMTP = new GreenMail(ServerSetup.SMTP.dynamicPort());

  static {
    SMTP.start();
  }

  @DynamicPropertySource
  static void smtp(DynamicPropertyRegistry registre) {
    registre.add("spring.mail.host", () -> "127.0.0.1");
    registre.add("spring.mail.port", () -> SMTP.getSmtp().getPort());
    registre.add("sentinelle.notifications.expediteur", () -> "sentinelle@hopital.example");
    registre.add(
        "sentinelle.notifications.url-interface", () -> "https://sentinelle.hopital.example/");
  }

  static final String INFIRMIER = "P-INF-01";
  static final String COURRIEL_INFIRMIER = "infirmier@hopital.example";
  static final String COURRIEL_DPO = "dpo@hopital.example";
  static final String COURRIEL_RSSI = "rssi@hopital.example";

  /** Annuaire de test : une adresse par personne et par rôle, quel que soit l'établissement. */
  @TestConfiguration(proxyBeanMethods = false)
  static class AnnuaireDeTest {
    @Bean
    @Primary
    Annuaire annuaireDeTest() {
      return new Annuaire() {
        @Override
        public List<String> personne(String etablissement, String personneId) {
          return INFIRMIER.equals(personneId) ? List.of(COURRIEL_INFIRMIER) : List.of();
        }

        @Override
        public List<String> utilisateur(String etablissement, String nomUtilisateur) {
          return List.of(nomUtilisateur + "@hopital.example");
        }

        @Override
        public List<String> role(String etablissement, Role role) {
          return switch (role) {
            case DPO -> List.of(COURRIEL_DPO);
            case RSSI -> List.of(COURRIEL_RSSI);
            default -> List.of();
          };
        }
      };
    }
  }

  @Autowired private EtablissementService etablissements;
  @Autowired private AlerteRepository alertes;
  @Autowired private SentinelleProperties proprietes;
  @Autowired private JournalAuditService journal;

  private String etab;

  @BeforeEach
  void vider() throws Exception {
    SMTP.purgeEmailFromAllMailboxes();
  }

  @Test
  @DisplayName("L7.1 demande de justification et relance : courriel à la personne, sans détail")
  void justificationEtRelance() throws Exception {
    etab = "notif-justif";
    UUID etabId = etablissements.creer(etab, "Hôpital de Pikine", null, null).getId();
    IriPivot iri = IriPivot.pour(proprietes.iriBase(), etab);
    Alerte alerte =
        alertes.save(
            new Alerte(
                etabId,
                "A01",
                iri.iri("acces", "A-1"),
                new Constat(
                    TypeSujet.ACCES,
                    "A-1",
                    iri.iri("personne", INFIRMIER),
                    "Awa Ndiaye",
                    "Urgences",
                    Instant.parse("2026-11-20T10:00:00Z"),
                    "Accès au dossier HX-0123456789abcdef sans relation de soin",
                    Map.of("code", "A01")),
                Gravite.ELEVEE,
                null,
                DATE_REFERENCE));
    RequestPostProcessor dpo = Jetons.jeton("dpo.notif", List.of(Role.DPO), List.of(etab), null);

    transition(dpo, alerte.getId(), "{\"action\":\"PRENDRE_EN_CHARGE\",\"version\":0}");
    assertThat(SMTP.waitForIncomingEmail(1_000, 1))
        .as("aucun courriel pour une prise en charge")
        .isFalse();
    transition(
        dpo,
        alerte.getId(),
        "{\"action\":\"DEMANDER_JUSTIFICATION\",\"version\":1,"
            + "\"commentaire\":\"Merci d'expliquer l'accès au dossier HX-0123456789abcdef\"}");

    assertThat(SMTP.waitForIncomingEmail(10_000, 1)).isTrue();
    MimeMessage demande = SMTP.getReceivedMessages()[0];
    assertThat(adresses(demande)).containsExactly(COURRIEL_INFIRMIER);
    assertThat(demande.getFrom()[0].toString()).isEqualTo("sentinelle@hopital.example");
    assertThat(demande.getSubject()).isEqualTo("[Sentinelle] Une justification vous est demandée");
    String corps = texte(demande);
    assertThat(corps)
        .contains("Hôpital de Pikine")
        .contains("20 novembre 2026 à 10h00") // Africa/Dakar = UTC
        .contains("https://sentinelle.hopital.example/mes-alertes")
        // Minimisation : ni patient, ni nom, ni commentaire de l'analyste, ni explication.
        .doesNotContain("HX-")
        .doesNotContain("Awa Ndiaye")
        .doesNotContain("Merci d'expliquer")
        .doesNotContain("Urgences");

    transition(dpo, alerte.getId(), "{\"action\":\"RELANCER\",\"version\":2}");
    assertThat(SMTP.waitForIncomingEmail(10_000, 2)).isTrue();
    MimeMessage relance = SMTP.getReceivedMessages()[1];
    assertThat(adresses(relance)).containsExactly(COURRIEL_INFIRMIER);
    assertThat(relance.getSubject()).startsWith("[Sentinelle] Relance");

    List<String> notifications = notificationsJournalisees(2);
    assertThat(notifications)
        .containsExactly(
            "DEMANDE_JUSTIFICATION alerte/" + alerte.getId() + " : 1/1 envoyé(s) SUCCES",
            "RELANCE alerte/" + alerte.getId() + " : 1/1 envoyé(s) SUCCES");
  }

  @Test
  @DisplayName("L7.1 personne sans adresse : rien n'est envoyé, l'échec est journalisé")
  void sansDestinataire() throws Exception {
    etab = "notif-vide";
    UUID etabId = etablissements.creer(etab, "Hôpital", null, null).getId();
    IriPivot iri = IriPivot.pour(proprietes.iriBase(), etab);
    Alerte alerte =
        alertes.save(
            new Alerte(
                etabId,
                "A04",
                iri.iri("acces", "A-2"),
                new Constat(
                    TypeSujet.ACCES,
                    "A-2",
                    iri.iri("personne", "P-INCONNU"),
                    null,
                    null,
                    Instant.parse("2026-11-20T10:00:00Z"),
                    "Explication",
                    Map.of("code", "A04")),
                Gravite.MOYENNE,
                null,
                DATE_REFERENCE));
    RequestPostProcessor dpo = Jetons.jeton("dpo.notif", List.of(Role.DPO), List.of(etab), null);
    transition(dpo, alerte.getId(), "{\"action\":\"PRENDRE_EN_CHARGE\",\"version\":0}");
    transition(dpo, alerte.getId(), "{\"action\":\"DEMANDER_JUSTIFICATION\",\"version\":1}");

    assertThat(notificationsJournalisees(1))
        .containsExactly(
            "DEMANDE_JUSTIFICATION alerte/" + alerte.getId() + " : aucun destinataire ERREUR");
    assertThat(SMTP.getReceivedMessages()).isEmpty();
  }

  @Test
  @DisplayName("L7.1 exécution : un courriel par code CRITIQUE aux DPO et RSSI qui le traitent")
  void alertesCritiques() throws Exception {
    etab = "notif-crit";
    JeuEchantillon jeu = new JeuEchantillon(mvc, json);
    mvc.perform(
            post("/api/v1/etablissements")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + etab + "\",\"nom\":\"CHU de Fann\"}"))
        .andExpect(status().isCreated());
    jeu.deposerTout(etab);
    String id =
        lire(mvc.perform(post("/api/v1/etablissements/{e}/executions", etab))
                .andExpect(status().isAccepted())
                .andReturn())
            .get("id")
            .asText();
    attendre(
        () -> {
          try {
            return lire(mvc.perform(get("/api/v1/etablissements/{e}/executions/{id}", etab, id))
                    .andReturn())
                .get("statut")
                .asText();
          } catch (Exception e) {
            throw new IllegalStateException(e);
          }
        },
        s -> !s.equals("EN_COURS"));

    // Échantillon : A05 (A-0011) et A07 (A-0008) sont CRITIQUES. A05 est traité par le DPO et le
    // RSSI, A07 par le DPO seul (docs/07 §2).
    assertThat(SMTP.waitForIncomingEmail(20_000, 3)).isTrue();
    assertThat(SMTP.waitForIncomingEmail(1_000, 4)).isFalse();
    Set<String> recus = new TreeSet<>();
    for (MimeMessage m : SMTP.getReceivedMessages()) {
      recus.add(adresses(m).get(0) + " " + m.getSubject());
      assertThat(texte(m))
          .contains("https://sentinelle.hopital.example/alertes/")
          .doesNotContain("HX-");
    }
    assertThat(recus)
        .containsExactly(
            COURRIEL_DPO + " [Sentinelle] Nouvelle alerte critique A05 — CHU de Fann",
            COURRIEL_DPO + " [Sentinelle] Nouvelle alerte critique A07 — CHU de Fann",
            COURRIEL_RSSI + " [Sentinelle] Nouvelle alerte critique A05 — CHU de Fann");
    assertThat(notificationsJournalisees(2))
        .containsExactlyInAnyOrder(
            "ALERTES_CRITIQUES A05 ×1 : 2/2 envoyé(s) SUCCES",
            "ALERTES_CRITIQUES A07 ×1 : 1/1 envoyé(s) SUCCES");
  }

  private void transition(RequestPostProcessor qui, UUID id, String corps) throws Exception {
    mvc.perform(
            post("/api/v1/alertes/{id}/transitions", id)
                .with(qui)
                .contentType(MediaType.APPLICATION_JSON)
                .content(corps))
        .andExpect(status().isOk());
  }

  /** Partie texte brut du courriel, décodée. */
  private static String texte(Part partie) throws Exception {
    if (partie.isMimeType("text/plain")) {
      return (String) partie.getContent();
    }
    if (partie.getContent() instanceof Multipart multi) {
      for (int i = 0; i < multi.getCount(); i++) {
        String t = texte(multi.getBodyPart(i));
        if (t != null) {
          return t;
        }
      }
    }
    return null;
  }

  private static List<String> adresses(Message m) throws Exception {
    return Arrays.stream(m.getAllRecipients()).map(Object::toString).toList();
  }

  /** Entrées NOTIFICATION du journal pour l'établissement du test, quand il y en a au moins n. */
  private List<String> notificationsJournalisees(int n) {
    return attendre(
        () ->
            journal.lister(List.of(etab), null, null, 0, 200).contenu().stream()
                .filter(e -> e.action().equals(NotificationService.ACTION))
                .sorted((a, b) -> Long.compare(a.id(), b.id()))
                .map(e -> e.ressource() + " " + e.resultat())
                .collect(Collectors.toList()),
        l -> l.size() >= n);
  }
}
