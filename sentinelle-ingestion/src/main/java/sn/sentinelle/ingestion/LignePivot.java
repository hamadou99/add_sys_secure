package sn.sentinelle.ingestion;

import java.util.List;

/**
 * Ligne validée d'un fichier pivot : un {@code record} par type de fichier ({@code docs/04} §2).
 * Les valeurs facultatives absentes valent {@code null} ; les identifiants patients sont déjà
 * pseudonymisés.
 */
public sealed interface LignePivot {

  /** Numéro de la ligne dans le fichier (l'en-tête est la ligne 1). */
  long numero();

  record Service(long numero, String id, String libelle, String rattacheA) implements LignePivot {}

  record Categorie(long numero, String id, String libelle, int niveauSensibilite, String serviceId)
      implements LignePivot {}

  record Role(long numero, String id, String libelle, TypeRole type) implements LignePivot {}

  record RolesIncompatibles(long numero, String roleA, String roleB) implements LignePivot {}

  record Politique(
      long numero,
      String id,
      TypePolitique type,
      String roleId,
      String categorieId,
      Action action,
      String libelle)
      implements LignePivot {}

  record Systeme(long numero, String id, String libelle) implements LignePivot {}

  record Personne(
      long numero,
      String id,
      String nom,
      String serviceId,
      List<String> roles,
      Horodatage dateArrivee,
      Horodatage dateDepart,
      String patientPseudo)
      implements LignePivot {}

  record Compte(
      long numero,
      String id,
      String login,
      String systemeId,
      String proprietaireId,
      boolean privilegie,
      boolean actif,
      Horodatage derniereConnexion)
      implements LignePivot {}

  record Patient(long numero, String pseudo, String dossierId) implements LignePivot {}

  record RelationSoin(
      long numero,
      String id,
      String patientPseudo,
      String professionnelId,
      String serviceId,
      Horodatage debut,
      Horodatage fin)
      implements LignePivot {}

  record Session(
      long numero,
      String id,
      String compteId,
      Horodatage debut,
      Horodatage fin,
      int dureeMaxMinutes,
      String approbateurId)
      implements LignePivot {}

  record Acces(
      long numero,
      String id,
      Horodatage horodatage,
      String personneId,
      String compteId,
      String patientPseudo,
      String categorieId,
      Action action,
      Contexte contexte,
      Decision decision,
      String justification,
      String poste)
      implements LignePivot {}

  enum TypeRole {
    CLINIQUE,
    TECHNIQUE
  }

  enum TypePolitique {
    PERMISSION,
    INTERDICTION
  }

  /** Action demandée ; {@link #pivot()} est la valeur de la colonne {@code action}. */
  enum Action {
    READ("read"),
    MODIFY("modify"),
    EXPORT("export"),
    ADMIN("admin");

    private final String pivot;

    Action(String pivot) {
      this.pivot = pivot;
    }

    public String pivot() {
      return pivot;
    }

    static Action depuisPivot(String valeur) {
      for (Action a : values()) {
        if (a.pivot.equals(valeur)) {
          return a;
        }
      }
      return null;
    }
  }

  enum Contexte {
    NORMAL,
    URGENCE
  }

  enum Decision {
    ACCORDE,
    REFUSE
  }
}
