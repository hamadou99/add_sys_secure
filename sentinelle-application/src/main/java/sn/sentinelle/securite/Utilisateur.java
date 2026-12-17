package sn.sentinelle.securite;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

/**
 * Utilisateur authentifié, tel que le décrit son jeton (docs/07 §2).
 *
 * @param nom identifiant de connexion ({@code preferred_username}), écrit dans les colonnes {@code
 *     depose_par}, {@code declenchee_par}, {@code acteur} et dans le journal d'audit
 * @param roles rôles de Sentinelle du jeton
 * @param etablissements codes des établissements que l'utilisateur peut voir (attribut {@code
 *     etablissements})
 * @param personneId identifiant source de la personne (attribut {@code personne_id}) ; lie un
 *     {@code PROFESSIONNEL} à ses alertes, {@code null} sinon
 */
public record Utilisateur(
    String nom, Set<Role> roles, Set<String> etablissements, String personneId) {

  public Utilisateur {
    roles = roles.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(roles));
    etablissements = Set.copyOf(etablissements);
  }

  public boolean a(Role role) {
    return roles.contains(role);
  }

  public boolean aUnDe(Role... candidats) {
    return Arrays.stream(candidats).anyMatch(roles::contains);
  }

  /** Vrai si l'établissement figure dans l'attribut {@code etablissements} du jeton. */
  public boolean voit(String codeEtablissement) {
    return codeEtablissement != null && etablissements.contains(codeEtablissement);
  }
}
