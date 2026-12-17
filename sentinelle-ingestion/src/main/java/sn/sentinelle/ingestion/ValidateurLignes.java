package sn.sentinelle.ingestion;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import sn.sentinelle.ingestion.ContexteIngestion.Entite;
import sn.sentinelle.ingestion.LignePivot.Action;
import sn.sentinelle.ingestion.LignePivot.Contexte;
import sn.sentinelle.ingestion.LignePivot.Decision;
import sn.sentinelle.ingestion.LignePivot.TypePolitique;
import sn.sentinelle.ingestion.LignePivot.TypeRole;

/**
 * Validation ligne à ligne ({@code docs/04} §2.4, EF-ING-03, L2.2) : colonnes obligatoires,
 * horodatages UTC, valeurs hors liste, nombres, booléens, références connues dans le graphe, {@code
 * fin < debut}, relation avec professionnel ET service (ou aucun). Les identifiants patients sont
 * pseudonymisés au passage (EF-ING-07). Une ligne invalide lève {@link LigneInvalide} avec un motif
 * en français.
 */
public final class ValidateurLignes {

  private final ContexteIngestion contexte;
  private final Pseudonymiseur pseudonymiseur;

  public ValidateurLignes(ContexteIngestion contexte, Pseudonymiseur pseudonymiseur) {
    this.contexte = contexte;
    this.pseudonymiseur = pseudonymiseur;
  }

  /**
   * Valide une ligne et la convertit en {@link LignePivot}. Les références de {@code services.csv}
   * vers d'autres services du même fichier ({@code rattache_a}) sont vérifiées à part, une fois le
   * fichier lu ({@link IngesteurPivot}).
   *
   * @throws LigneInvalide si la ligne doit être rejetée
   */
  public LignePivot valider(TypeFichier type, LigneBrute brute) {
    Champs c = new Champs(brute);
    if (brute.nbChamps() != type.colonnes().size()) {
      throw new LigneInvalide(
          "Nombre de champs incorrect : "
              + brute.nbChamps()
              + " au lieu de "
              + type.colonnes().size()
              + ".");
    }
    for (String colonne : type.colonnes()) {
      if (type.obligatoires().contains(colonne) && brute.valeur(colonne) == null) {
        throw new LigneInvalide("Colonne obligatoire « " + colonne + " » vide.");
      }
    }
    long n = brute.numero();
    return switch (type) {
      case SERVICES ->
          new LignePivot.Service(
              n, c.texte("service_id"), c.texte("libelle"), c.texte("rattache_a"));
      case CATEGORIES -> {
        int niveau = c.entier("niveau_sensibilite", 1, 3);
        String service = c.reference("service_id", Entite.SERVICE);
        yield new LignePivot.Categorie(
            n, c.texte("categorie_id"), c.texte("libelle"), niveau, service);
      }
      case ROLES ->
          new LignePivot.Role(
              n, c.texte("role_id"), c.texte("libelle"), c.liste("type", TypeRole.class));
      case ROLES_INCOMPATIBLES ->
          new LignePivot.RolesIncompatibles(
              n, c.reference("role_a", Entite.ROLE), c.reference("role_b", Entite.ROLE));
      case POLITIQUES -> {
        TypePolitique typePolitique = c.liste("type", TypePolitique.class);
        Action action = c.action("action");
        yield new LignePivot.Politique(
            n,
            c.texte("politique_id"),
            typePolitique,
            c.reference("role_id", Entite.ROLE),
            c.reference("categorie_id", Entite.CATEGORIE),
            action,
            c.texte("libelle"));
      }
      case SYSTEMES -> new LignePivot.Systeme(n, c.texte("systeme_id"), c.texte("libelle"));
      case PERSONNES -> {
        Horodatage arrivee = c.horodatage("date_arrivee");
        Horodatage depart = c.horodatage("date_depart");
        String pseudo = c.pseudo("patient_pseudo");
        String service = c.reference("service_id", Entite.SERVICE);
        List<String> roles =
            Arrays.stream(c.texte("roles").split("\\|")).filter(r -> !r.isEmpty()).toList();
        for (String role : roles) {
          if (!contexte.existe(Entite.ROLE, role)) {
            throw inconnue(Entite.ROLE, role, "roles");
          }
        }
        yield new LignePivot.Personne(
            n, c.texte("personne_id"), c.texte("nom"), service, roles, arrivee, depart, pseudo);
      }
      case COMPTES -> {
        boolean privilegie = c.booleen("privilegie");
        boolean actif = c.booleen("actif");
        Horodatage derniere = c.horodatage("derniere_connexion");
        yield new LignePivot.Compte(
            n,
            c.texte("compte_id"),
            c.texte("login"),
            c.reference("systeme_id", Entite.SYSTEME),
            c.reference("proprietaire_id", Entite.PERSONNE),
            privilegie,
            actif,
            derniere);
      }
      case PATIENTS -> new LignePivot.Patient(n, c.pseudo("patient_pseudo"), c.texte("dossier_id"));
      case RELATIONS_SOIN -> {
        Horodatage debut = c.horodatage("debut");
        Horodatage fin = c.horodatage("fin");
        verifierOrdre(debut, fin);
        if ((c.texte("professionnel_id") == null) == (c.texte("service_id") == null)) {
          throw new LigneInvalide(
              "Une relation de soin porte exactement un « professionnel_id » ou un « service_id »"
                  + " (relation individuelle ou collective).");
        }
        String pseudo = c.pseudo("patient_pseudo");
        c.verifierPatient(pseudo, false);
        yield new LignePivot.RelationSoin(
            n,
            c.texte("relation_id"),
            pseudo,
            c.reference("professionnel_id", Entite.PERSONNE),
            c.reference("service_id", Entite.SERVICE),
            debut,
            fin);
      }
      case SESSIONS -> {
        Horodatage debut = c.horodatage("debut");
        Horodatage fin = c.horodatage("fin");
        verifierOrdre(debut, fin);
        int dureeMax = c.entier("duree_max_min", 1, Integer.MAX_VALUE);
        yield new LignePivot.Session(
            n,
            c.texte("session_id"),
            c.reference("compte_id", Entite.COMPTE),
            debut,
            fin,
            dureeMax,
            c.reference("approbateur_id", Entite.PERSONNE));
      }
      case ACCES -> {
        Horodatage horodatage = c.horodatage("horodatage");
        Action action = c.action("action");
        Contexte contexteAcces = c.liste("contexte", Contexte.class);
        Decision decision = c.liste("decision", Decision.class);
        String pseudo = c.pseudo("patient_pseudo");
        String personne = c.reference("personne_id", Entite.PERSONNE);
        String compte = c.reference("compte_id", Entite.COMPTE);
        String categorie = c.reference("categorie_id", Entite.CATEGORIE);
        c.verifierPatient(pseudo, true);
        yield new LignePivot.Acces(
            n,
            c.texte("acces_id"),
            horodatage,
            personne,
            compte,
            pseudo,
            categorie,
            action,
            contexteAcces,
            decision,
            c.texte("justification"),
            c.texte("poste"));
      }
    };
  }

  private static void verifierOrdre(Horodatage debut, Horodatage fin) {
    if (fin != null && fin.compareTo(debut) < 0) {
      throw new LigneInvalide(
          "La fin (" + fin.texte() + ") est antérieure au début (" + debut.texte() + ").");
    }
  }

  static LigneInvalide inconnue(Entite entite, String id, String colonne) {
    return new LigneInvalide(
        "Référence inconnue : "
            + entite.libelle()
            + " « "
            + id
            + " » (colonne « "
            + colonne
            + " ») absent du lot et des lots déjà importés.");
  }

  /** Accès typé aux valeurs d'une ligne ; chaque erreur lève {@link LigneInvalide}. */
  private final class Champs {

    private final LigneBrute brute;

    Champs(LigneBrute brute) {
      this.brute = brute;
    }

    String texte(String colonne) {
      return brute.valeur(colonne);
    }

    Horodatage horodatage(String colonne) {
      String v = texte(colonne);
      if (v == null) {
        return null;
      }
      return Horodatage.lire(v)
          .orElseThrow(
              () ->
                  new LigneInvalide(
                      "Horodatage « "
                          + v
                          + " » invalide (colonne « "
                          + colonne
                          + " ») : ISO 8601 en UTC avec suffixe Z attendu, par exemple"
                          + " 2026-11-20T03:30:00Z."));
    }

    int entier(String colonne, int min, int max) {
      String v = texte(colonne);
      try {
        int valeur = Integer.parseInt(v);
        if (valeur >= min && valeur <= max) {
          return valeur;
        }
      } catch (NumberFormatException e) {
        // motif commun ci-dessous
      }
      String bornes =
          max == Integer.MAX_VALUE ? "entier ≥ " + min : "entier de " + min + " à " + max;
      throw new LigneInvalide(
          "Valeur « " + v + " » invalide (colonne « " + colonne + " ») : " + bornes + " attendu.");
    }

    boolean booleen(String colonne) {
      String v = texte(colonne);
      if ("true".equals(v) || "false".equals(v)) {
        return Boolean.parseBoolean(v);
      }
      throw horsListe(colonne, v, "true, false");
    }

    <E extends Enum<E>> E liste(String colonne, Class<E> valeurs) {
      String v = texte(colonne);
      for (E e : valeurs.getEnumConstants()) {
        if (e.name().equals(v)) {
          return e;
        }
      }
      throw horsListe(
          colonne,
          v,
          Arrays.stream(valeurs.getEnumConstants())
              .map(Enum::name)
              .collect(Collectors.joining(", ")));
    }

    Action action(String colonne) {
      String v = texte(colonne);
      Action a = Action.depuisPivot(v);
      if (a == null) {
        throw horsListe(
            colonne,
            v,
            Arrays.stream(Action.values()).map(Action::pivot).collect(Collectors.joining(", ")));
      }
      return a;
    }

    /** Référence facultative ou obligatoire : {@code null} si vide, sinon doit exister. */
    String reference(String colonne, Entite entite) {
      String v = texte(colonne);
      if (v != null && !contexte.existe(entite, v)) {
        throw inconnue(entite, v, colonne);
      }
      return v;
    }

    String pseudo(String colonne) {
      String v = texte(colonne);
      if (v == null) {
        return null;
      }
      String pseudo = pseudonymiseur.pseudonymiser(v);
      return pseudo.isEmpty() ? null : pseudo;
    }

    void verifierPatient(String pseudo, boolean dossierRequis) {
      if (!contexte.existe(Entite.PATIENT, pseudo)) {
        throw inconnue(Entite.PATIENT, pseudo, "patient_pseudo");
      }
      if (dossierRequis && contexte.dossier(pseudo).isEmpty()) {
        throw new LigneInvalide(
            "Le patient « " + pseudo + " » n'a pas de dossier connu (déposer patients.csv avant).");
      }
    }

    private LigneInvalide horsListe(String colonne, String v, String admises) {
      return new LigneInvalide(
          "Valeur « "
              + v
              + " » hors liste (colonne « "
              + colonne
              + " ») ; valeurs admises : "
              + admises
              + ".");
    }
  }

  /** Ligne rejetée ; le message est le motif en français. */
  public static final class LigneInvalide extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public LigneInvalide(String motif) {
      super(motif, null, false, false);
    }
  }
}
