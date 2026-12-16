package sn.sentinelle.ingestion;

import java.util.List;
import java.util.Set;

/**
 * Fichiers du format pivot ({@code docs/04} §2), déclarés dans l'ordre de dépôt imposé par les
 * références ({@code docs/08}, lot 3) : un fichier ne référence que des entités des fichiers qui le
 * précèdent (ou de lui-même pour {@code services.csv}).
 */
public enum TypeFichier {
  SERVICES(
      "referentiel/services.csv",
      List.of("service_id", "libelle", "rattache_a"),
      Set.of("service_id", "libelle"),
      ModeStockage.REMPLACEMENT),
  CATEGORIES(
      "referentiel/categories.csv",
      List.of("categorie_id", "libelle", "niveau_sensibilite", "service_id"),
      Set.of("categorie_id", "libelle", "niveau_sensibilite"),
      ModeStockage.REMPLACEMENT),
  ROLES(
      "referentiel/roles.csv",
      List.of("role_id", "libelle", "type"),
      Set.of("role_id", "libelle", "type"),
      ModeStockage.REMPLACEMENT),
  /**
   * Les incompatibilités portent sur les sujets « rôle » : un remplacement effacerait les rôles.
   */
  ROLES_INCOMPATIBLES(
      "referentiel/roles_incompatibles.csv",
      List.of("role_a", "role_b"),
      Set.of("role_a", "role_b"),
      ModeStockage.AJOUT),
  POLITIQUES(
      "referentiel/politiques.csv",
      List.of("politique_id", "type", "role_id", "categorie_id", "action", "libelle"),
      Set.of("politique_id", "type", "role_id", "categorie_id", "action", "libelle"),
      ModeStockage.REMPLACEMENT),
  SYSTEMES(
      "referentiel/systemes.csv",
      List.of("systeme_id", "libelle"),
      Set.of("systeme_id", "libelle"),
      ModeStockage.REMPLACEMENT),
  PERSONNES(
      "personnes.csv",
      List.of(
          "personne_id",
          "nom",
          "service_id",
          "roles",
          "date_arrivee",
          "date_depart",
          "patient_pseudo"),
      Set.of("personne_id", "nom", "service_id", "roles"),
      ModeStockage.REMPLACEMENT),
  COMPTES(
      "comptes.csv",
      List.of(
          "compte_id",
          "login",
          "systeme_id",
          "proprietaire_id",
          "privilegie",
          "actif",
          "derniere_connexion"),
      Set.of("compte_id", "login", "systeme_id", "privilegie", "actif"),
      ModeStockage.REMPLACEMENT),
  /** Le sujet « patient » peut être une personne (A04) : un remplacement effacerait la personne. */
  PATIENTS(
      "patients.csv",
      List.of("patient_pseudo", "dossier_id"),
      Set.of("patient_pseudo", "dossier_id"),
      ModeStockage.AJOUT),
  RELATIONS_SOIN(
      "relations_soin.csv",
      List.of("relation_id", "patient_pseudo", "professionnel_id", "service_id", "debut", "fin"),
      Set.of("relation_id", "patient_pseudo", "debut"),
      ModeStockage.AJOUT),
  SESSIONS(
      "sessions_privilegiees.csv",
      List.of("session_id", "compte_id", "debut", "fin", "duree_max_min", "approbateur_id"),
      Set.of("session_id", "compte_id", "debut", "duree_max_min"),
      ModeStockage.AJOUT),
  ACCES(
      "acces.csv",
      List.of(
          "acces_id",
          "horodatage",
          "personne_id",
          "compte_id",
          "patient_pseudo",
          "categorie_id",
          "action",
          "contexte",
          "decision",
          "justification",
          "poste"),
      Set.of(
          "acces_id",
          "horodatage",
          "personne_id",
          "patient_pseudo",
          "categorie_id",
          "action",
          "contexte",
          "decision"),
      ModeStockage.AJOUT);

  private final String chemin;
  private final List<String> colonnes;
  private final Set<String> obligatoires;
  private final ModeStockage mode;

  TypeFichier(String chemin, List<String> colonnes, Set<String> obligatoires, ModeStockage mode) {
    this.chemin = chemin;
    this.colonnes = colonnes;
    this.obligatoires = obligatoires;
    this.mode = mode;
  }

  /** Chemin relatif dans un jeu pivot (par exemple {@code referentiel/services.csv}). */
  public String chemin() {
    return chemin;
  }

  /** En-têtes exacts, dans l'ordre de la spécification. */
  public List<String> colonnes() {
    return colonnes;
  }

  /** Colonnes dont la valeur ne peut pas être vide. */
  public Set<String> obligatoires() {
    return obligatoires;
  }

  public ModeStockage mode() {
    return mode;
  }
}
