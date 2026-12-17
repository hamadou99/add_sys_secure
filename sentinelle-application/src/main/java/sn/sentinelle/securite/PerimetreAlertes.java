package sn.sentinelle.securite;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.domain.Specification;

/**
 * Alertes qu'un utilisateur peut lire, selon ses rôles (docs/07 §2, L5.2) :
 *
 * <ul>
 *   <li>{@code AUDITEUR} : toutes ;
 *   <li>{@code DPO} : volet A (A01 à A08) ;
 *   <li>{@code RSSI} : volet B, A05 et A08 ;
 *   <li>{@code ADMIN_ETABLISSEMENT} : volet B ;
 *   <li>{@code ADMIN_PLATEFORME}, {@code PROFESSIONNEL} : aucune (le professionnel passe par « Mes
 *       alertes »).
 * </ul>
 *
 * Plusieurs rôles cumulent leurs périmètres. Le même objet sert au filtre SQL ({@link #predicat})
 * et aux contrôles sur une alerte déjà chargée ({@link #admet}), pour qu'ils ne divergent jamais.
 *
 * @param tout aucune restriction
 * @param volets volets entiers admis ({@code A}, {@code B})
 * @param codes codes admis en plus des volets
 */
public record PerimetreAlertes(boolean tout, Set<String> volets, Set<String> codes) {

  /** Codes du volet A également traités par le RSSI (docs/07 §2). */
  public static final Set<String> CODES_A_DU_RSSI = Set.of("A05", "A08");

  public static final PerimetreAlertes AUCUN = new PerimetreAlertes(false, Set.of(), Set.of());

  public PerimetreAlertes {
    volets = Set.copyOf(volets);
    codes = Set.copyOf(codes);
  }

  /** Périmètre de lecture d'un utilisateur (union des périmètres de ses rôles). */
  public static PerimetreAlertes lecture(Utilisateur u) {
    if (u.a(Role.AUDITEUR)) {
      return new PerimetreAlertes(true, Set.of(), Set.of());
    }
    PerimetreAlertes p = AUCUN;
    if (u.a(Role.DPO)) {
      p = p.union(du(Role.DPO));
    }
    if (u.a(Role.RSSI)) {
      p = p.union(du(Role.RSSI));
    }
    if (u.a(Role.ADMIN_ETABLISSEMENT)) {
      p = p.union(new PerimetreAlertes(false, Set.of("B"), Set.of()));
    }
    return p;
  }

  /** Périmètre de traitement d'un rôle du circuit de revue ({@code DPO} ou {@code RSSI}). */
  public static PerimetreAlertes du(Role role) {
    return switch (role) {
      case DPO -> new PerimetreAlertes(false, Set.of("A"), Set.of());
      case RSSI -> new PerimetreAlertes(false, Set.of("B"), CODES_A_DU_RSSI);
      default -> AUCUN;
    };
  }

  public PerimetreAlertes union(PerimetreAlertes autre) {
    if (tout || autre.tout) {
      return new PerimetreAlertes(true, Set.of(), Set.of());
    }
    Set<String> v = new java.util.TreeSet<>(volets);
    v.addAll(autre.volets);
    Set<String> c = new java.util.TreeSet<>(codes);
    c.addAll(autre.codes);
    return new PerimetreAlertes(false, v, c);
  }

  public boolean admet(String code) {
    return tout
        || codes.contains(code)
        || (code != null && !code.isEmpty() && volets.contains(code.substring(0, 1)));
  }

  /** Spécification JPA sur l'attribut {@code code} de l'entité. */
  public <T> Specification<T> specification() {
    return (racine, requete, cb) -> predicat(cb, racine.get("code"));
  }

  /** Condition SQL équivalente à {@link #admet} sur la colonne {@code code}. */
  public Predicate predicat(CriteriaBuilder cb, Path<String> code) {
    if (tout) {
      return cb.conjunction();
    }
    List<Predicate> ou = new ArrayList<>();
    volets.stream().sorted().forEach(v -> ou.add(cb.like(code, v + "%")));
    if (!codes.isEmpty()) {
      ou.add(code.in(codes));
    }
    return ou.isEmpty() ? cb.disjunction() : cb.or(ou.toArray(Predicate[]::new));
  }
}
