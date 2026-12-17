package sn.sentinelle.notification;

import java.util.List;
import sn.sentinelle.securite.Role;

/**
 * Adresses de courriel des utilisateurs de Sentinelle. Seuls les utilisateurs actifs, dotés d'une
 * adresse et rattachés à l'établissement (attribut {@code etablissements}) sont renvoyés.
 */
public interface Annuaire {

  /** Utilisateurs liés à une personne du référentiel (attribut {@code personne_id}). */
  List<String> personne(String etablissement, String personneId);

  /** Utilisateur de ce nom de connexion. */
  List<String> utilisateur(String etablissement, String nomUtilisateur);

  /** Utilisateurs qui ont ce rôle. */
  List<String> role(String etablissement, Role role);
}
