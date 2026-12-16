package sn.sentinelle.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.apache.jena.rdf.model.Model;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import sn.sentinelle.semantique.MagasinFaits;

/** L2.2 : validation ligne à ligne ({@code docs/04} §2.4), motifs, seuil de rejet. */
class IngesteurPivotTest {

  static final String ENTETE_ACCES =
      "acces_id;horodatage;personne_id;compte_id;patient_pseudo;categorie_id;action;contexte;decision;justification;poste\n";
  static final String ACCES_VALIDE =
      "A-9001;2026-11-03T09:12:00Z;P-MED-01;C-001;HX-0001;donnees_cliniques;read;NORMAL;ACCORDE;;PC-1\n";

  private static Model faits;

  @BeforeAll
  static void charger() {
    faits = JeuPivot.ingerer(JeuPivot.ECHANTILLON).faits();
  }

  private static ContexteIngestion contexte() {
    return new ContexteIngestion(JeuPivot.IRI, faits);
  }

  private static ResultatIngestion ingerer(TypeFichier type, String contenu, double seuil) {
    return new IngesteurPivot(JeuPivot.pseudonymiseur(), seuil)
        .ingerer(type, JeuPivot.flux(contenu), contexte());
  }

  private static String motif(TypeFichier type, String entete, String ligne) {
    ResultatIngestion r = ingerer(type, entete + ligne, 1.0);
    assertThat(r.rejets()).as("rejets de %s", ligne).hasSize(1);
    assertThat(r.rejets().get(0).ligne()).isEqualTo(2);
    return r.rejets().get(0).motif();
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(
      delimiter = '|',
      value = {
        // colonne obligatoire vide
        "obligatoire|A-9;2026-11-03T09:12:00Z;;C-001;HX-0001;donnees_cliniques;read;NORMAL;ACCORDE;;|Colonne obligatoire « personne_id » vide.",
        // horodatage non UTC
        "fuseau|A-9;2026-11-03T09:12:00+01:00;P-MED-01;C-001;HX-0001;donnees_cliniques;read;NORMAL;ACCORDE;;|Horodatage « 2026-11-03T09:12:00+01:00 » invalide (colonne « horodatage »)",
        "date impossible|A-9;2026-02-30T09:12:00Z;P-MED-01;C-001;HX-0001;donnees_cliniques;read;NORMAL;ACCORDE;;|invalide (colonne « horodatage »)",
        // valeurs hors liste
        "action|A-9;2026-11-03T09:12:00Z;P-MED-01;C-001;HX-0001;donnees_cliniques;delete;NORMAL;ACCORDE;;|Valeur « delete » hors liste (colonne « action ») ; valeurs admises : read, modify, export, admin.",
        "contexte|A-9;2026-11-03T09:12:00Z;P-MED-01;C-001;HX-0001;donnees_cliniques;read;normal;ACCORDE;;|Valeur « normal » hors liste (colonne « contexte »)",
        "decision|A-9;2026-11-03T09:12:00Z;P-MED-01;C-001;HX-0001;donnees_cliniques;read;NORMAL;OK;;|Valeur « OK » hors liste (colonne « decision »)",
        // références inconnues
        "personne|A-9;2026-11-03T09:12:00Z;P-X;C-001;HX-0001;donnees_cliniques;read;NORMAL;ACCORDE;;|Référence inconnue : personne « P-X » (colonne « personne_id »)",
        "compte|A-9;2026-11-03T09:12:00Z;P-MED-01;C-X;HX-0001;donnees_cliniques;read;NORMAL;ACCORDE;;|Référence inconnue : compte « C-X »",
        "categorie|A-9;2026-11-03T09:12:00Z;P-MED-01;C-001;HX-0001;donnees_x;read;NORMAL;ACCORDE;;|Référence inconnue : catégorie « donnees_x »",
        "patient|A-9;2026-11-03T09:12:00Z;P-MED-01;C-001;HX-9999;donnees_cliniques;read;NORMAL;ACCORDE;;|Référence inconnue : patient « HX-9999 »",
        "champs|A-9;2026-11-03T09:12:00Z;P-MED-01|Nombre de champs incorrect : 3 au lieu de 11."
      })
  @DisplayName("EF-ING-03 motifs de rejet d'une ligne d'accès")
  void motifsAcces(String cas, String ligne, String attendu) {
    assertThat(motif(TypeFichier.ACCES, ENTETE_ACCES, ligne + "\n")).contains(attendu);
  }

  @Test
  @DisplayName("EF-ING-03 relation de soin : fin < début, professionnel ET service, ou aucun")
  void relationsSoin() {
    String entete = "relation_id;patient_pseudo;professionnel_id;service_id;debut;fin\n";
    assertThat(
            motif(
                TypeFichier.RELATIONS_SOIN,
                entete,
                "R;HX-0001;P-MED-01;;2026-11-02T08:00:00Z;2026-11-01T08:00:00Z\n"))
        .startsWith("La fin (2026-11-01T08:00:00Z) est antérieure au début");
    assertThat(
            motif(
                TypeFichier.RELATIONS_SOIN,
                entete,
                "R;HX-0001;P-MED-01;urgences;2026-11-02T08:00:00Z;\n"))
        .contains("exactement un « professionnel_id » ou un « service_id »");
    assertThat(motif(TypeFichier.RELATIONS_SOIN, entete, "R;HX-0001;;;2026-11-02T08:00:00Z;\n"))
        .contains("exactement un");
    assertThat(
            motif(TypeFichier.RELATIONS_SOIN, entete, "R;HX-0001;;inconnu;2026-11-02T08:00:00Z;\n"))
        .contains("service « inconnu »");
  }

  @Test
  void sessionsEtComptesEtCategories() {
    String sessions = "session_id;compte_id;debut;fin;duree_max_min;approbateur_id\n";
    assertThat(motif(TypeFichier.SESSIONS, sessions, "S;C-010;2026-11-10T08:00:00Z;;0;\n"))
        .contains("entier ≥ 1 attendu");
    assertThat(motif(TypeFichier.SESSIONS, sessions, "S;C-010;2026-11-10T08:00:00Z;;x;\n"))
        .contains("Valeur « x » invalide");
    assertThat(
            motif(
                TypeFichier.SESSIONS,
                sessions,
                "S;C-010;2026-11-10T08:00:00Z;2026-11-10T07:00:00Z;60;\n"))
        .contains("antérieure");
    assertThat(motif(TypeFichier.SESSIONS, sessions, "S;C-010;2026-11-10T08:00:00Z;;60;P-X\n"))
        .contains("personne « P-X » (colonne « approbateur_id »)");
    String comptes =
        "compte_id;login;systeme_id;proprietaire_id;privilegie;actif;derniere_connexion\n";
    assertThat(motif(TypeFichier.COMPTES, comptes, "C;l;dpi;;oui;true;\n"))
        .contains(
            "Valeur « oui » hors liste (colonne « privilegie ») ; valeurs admises : true, false.");
    assertThat(motif(TypeFichier.COMPTES, comptes, "C;l;inconnu;;true;true;\n"))
        .contains("système « inconnu »");
    String categories = "categorie_id;libelle;niveau_sensibilite;service_id\n";
    assertThat(motif(TypeFichier.CATEGORIES, categories, "c;l;4;\n")).contains("entier de 1 à 3");
    String roles = "role_id;libelle;type\n";
    assertThat(motif(TypeFichier.ROLES, roles, "r;l;CLINIC\n")).contains("CLINIQUE, TECHNIQUE");
    String personnes = "personne_id;nom;service_id;roles;date_arrivee;date_depart;patient_pseudo\n";
    assertThat(motif(TypeFichier.PERSONNES, personnes, "P;N;dsi;role_x;;;\n"))
        .contains("rôle « role_x » (colonne « roles »)");
    String politiques = "politique_id;type;role_id;categorie_id;action;libelle\n";
    assertThat(
            motif(TypeFichier.POLITIQUES, politiques, "P;AUTRE;role_medecin;donnees_vih;read;l\n"))
        .contains("PERMISSION, INTERDICTION");
    assertThat(
            motif(
                TypeFichier.ROLES_INCOMPATIBLES, "role_a;role_b\n", "role_medecin;role_inconnu\n"))
        .contains("rôle « role_inconnu »");
  }

  @Test
  void accesSurPatientSansDossierRejete() {
    // HX-STAFF-01 a un dossier ; un patient connu par une personne seule n'en a pas.
    Model sansDossier =
        faits.difference(
            faits
                .listStatements(
                    null, Vocabulaire.DOSSIER_DE, (org.apache.jena.rdf.model.RDFNode) null)
                .toModel());
    ResultatIngestion r =
        new IngesteurPivot(JeuPivot.pseudonymiseur(), 1.0)
            .ingerer(
                TypeFichier.ACCES,
                JeuPivot.flux(ENTETE_ACCES + ACCES_VALIDE.replace("HX-0001", "HX-STAFF-01")),
                new ContexteIngestion(JeuPivot.IRI, sansDossier));
    assertThat(r.rejets())
        .extracting(Rejet::motif)
        .first()
        .asString()
        .contains("n'a pas de dossier connu");
  }

  @Test
  @DisplayName("EF-ING-03 au-delà de 5 % de rejets, le fichier est refusé en bloc")
  void seuilDeRejetParDefaut() {
    StringBuilder contenu = new StringBuilder(ENTETE_ACCES);
    for (int i = 0; i < 19; i++) {
      contenu.append(ACCES_VALIDE.replace("A-9001", "A-" + i));
    }
    contenu.append(ACCES_VALIDE.replace("P-MED-01", "P-INCONNU"));
    ResultatIngestion unSurVingt =
        new IngesteurPivot(JeuPivot.pseudonymiseur())
            .ingerer(TypeFichier.ACCES, JeuPivot.flux(contenu.toString()), contexte());
    assertThat(unSurVingt.statut()).isEqualTo(StatutIngestion.IMPORTE_AVEC_REJETS);
    assertThat(unSurVingt.nbLignes()).isEqualTo(20);
    assertThat(unSurVingt.nbRejets()).isEqualTo(1);
    assertThat(unSurVingt.rejets().get(0).ligne()).isEqualTo(21);
    assertThat(unSurVingt.nbTriplets()).isPositive();

    contenu.append(ACCES_VALIDE.replace("P-MED-01", "P-INCONNU"));
    ResultatIngestion deuxSurVingtEtUn =
        new IngesteurPivot(JeuPivot.pseudonymiseur())
            .ingerer(TypeFichier.ACCES, JeuPivot.flux(contenu.toString()), contexte());
    assertThat(deuxSurVingtEtUn.statut()).isEqualTo(StatutIngestion.REFUSE);
    assertThat(deuxSurVingtEtUn.motifRefus())
        .contains("Taux de rejet de 9,5 %")
        .contains("seuil de 5,0 %");
    assertThat(deuxSurVingtEtUn.nbTriplets()).isZero();
    assertThat(deuxSurVingtEtUn.nbRejets()).isEqualTo(2);
  }

  @Test
  void seuilParametrable() {
    String contenu = ENTETE_ACCES + ACCES_VALIDE + ACCES_VALIDE.replace("P-MED-01", "P-X");
    assertThat(ingerer(TypeFichier.ACCES, contenu, 0.5).statut())
        .isEqualTo(StatutIngestion.IMPORTE_AVEC_REJETS);
    assertThat(ingerer(TypeFichier.ACCES, contenu, 0.0).statut()).isEqualTo(StatutIngestion.REFUSE);
    assertThatThrownBy(() -> new IngesteurPivot(JeuPivot.pseudonymiseur(), 1.5))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new IngesteurPivot(JeuPivot.pseudonymiseur(), Double.NaN))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("EF-ING-07 fichier avec une colonne nom_patient refusé en bloc, sans triplet")
  void nomPatientRefuseEnBloc() {
    ResultatIngestion r =
        ingerer(TypeFichier.PATIENTS, "patient_pseudo;dossier_id;nom_patient\nHX-1;D;Awa\n", 1.0);
    assertThat(r.statut()).isEqualTo(StatutIngestion.REFUSE);
    assertThat(r.motifRefus()).contains("nom_patient");
    assertThat(r.nbTriplets()).isZero();
  }

  @Test
  @DisplayName("EF-ING-07 un identifiant patient en clair est pseudonymisé à l'ingestion")
  void identifiantEnClairPseudonymise() {
    ResultatIngestion r =
        ingerer(TypeFichier.PATIENTS, "patient_pseudo;dossier_id\nPAT-000042;DOS-42\n", 0);
    String pseudo = JeuPivot.pseudonymiseur().pseudonymiser("PAT-000042");
    assertThat(r.statut()).isEqualTo(StatutIngestion.IMPORTE);
    assertThat(r.modele().contains(null, Vocabulaire.IDENTIFIANT_PATIENT, pseudo)).isTrue();
    assertThat(r.modele().toString()).doesNotContain("PAT-000042");
  }

  @Test
  @DisplayName("Services : rattachement à un service plus bas dans le fichier, ou inconnu")
  void rattachementsDeServices() {
    String entete = "service_id;libelle;rattache_a\n";
    ResultatIngestion r =
        new IngesteurPivot(JeuPivot.pseudonymiseur(), 1.0)
            .ingerer(
                TypeFichier.SERVICES,
                JeuPivot.flux(
                    entete
                        + "unite;Unité;pole\n"
                        + "pole;Pôle;hop\n"
                        + "hop;Hôpital;\n"
                        + "orphelin;Orphelin;absent\n"
                        + "fils;Fils;orphelin\n"),
                ContexteIngestion.vide(JeuPivot.IRI));
    assertThat(r.rejets()).extracting(Rejet::ligne).containsExactly(5L, 6L);
    assertThat(r.rejets().get(0).motif()).contains("service « absent » (colonne « rattache_a »)");
    assertThat(r.modele().listSubjects().toList()).hasSize(3);
  }

  @Test
  void fichierVideImporte() {
    ResultatIngestion r = ingerer(TypeFichier.SYSTEMES, "systeme_id;libelle\n", 0);
    assertThat(r.statut()).isEqualTo(StatutIngestion.IMPORTE);
    assertThat(r.nbLignes()).isZero();
  }

  @Test
  @DisplayName("EF-ING-04 référentiel en remplacement, événements en ajout")
  void stockageSelonLeType() {
    try (MagasinFaits magasin = MagasinFaits.enMemoire()) {
      IngesteurPivot ingesteur = new IngesteurPivot(JeuPivot.pseudonymiseur());
      ContexteIngestion vide = ContexteIngestion.vide(JeuPivot.IRI);
      String entete = "systeme_id;libelle\n";
      IngesteurPivot.stocker(
          ingesteur.ingerer(TypeFichier.SYSTEMES, JeuPivot.flux(entete + "dpi;Ancien\n"), vide),
          magasin,
          "demo");
      IngesteurPivot.stocker(
          ingesteur.ingerer(TypeFichier.SYSTEMES, JeuPivot.flux(entete + "dpi;Nouveau\n"), vide),
          magasin,
          "demo");
      assertThat(
              magasin
                  .copier("demo")
                  .listObjectsOfProperty(org.apache.jena.vocabulary.RDFS.label)
                  .toList())
          .extracting(n -> n.asLiteral().getString())
          .containsExactly("Nouveau");
      IngesteurPivot.stocker(
          ingesteur.ingerer(TypeFichier.SYSTEMES, JeuPivot.flux("x\n"), vide), magasin, "demo");
      assertThat(magasin.taille("demo")).isEqualTo(2);
    }
    assertThat(TypeFichier.ACCES.mode()).isEqualTo(ModeStockage.AJOUT);
    assertThat(TypeFichier.PERSONNES.mode()).isEqualTo(ModeStockage.REMPLACEMENT);
    assertThat(List.of(TypeFichier.values()).get(0)).isEqualTo(TypeFichier.SERVICES);
  }
}
