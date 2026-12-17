package sn.sentinelle.securite;

import java.util.Optional;

/**
 * Rôles des utilisateurs de Sentinelle (docs/07 §2), portés par le jeton Keycloak dans {@code
 * realm_access.roles}. L'autorité Spring correspondante est {@code ROLE_} suivi du nom.
 */
public enum Role {
  ADMIN_PLATEFORME,
  ADMIN_ETABLISSEMENT,
  DPO,
  RSSI,
  AUDITEUR,
  PROFESSIONNEL;

  public static final String PREFIXE = "ROLE_";

  public String autorite() {
    return PREFIXE + name();
  }

  /** Rôle d'un nom de rôle Keycloak ; vide si le nom n'est pas un rôle de Sentinelle. */
  public static Optional<Role> depuis(String nom) {
    for (Role r : values()) {
      if (r.name().equals(nom)) {
        return Optional.of(r);
      }
    }
    return Optional.empty();
  }
}
