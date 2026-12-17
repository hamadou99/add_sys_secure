package sn.sentinelle.alerte;

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import sn.sentinelle.securite.PerimetreAlertes;
import sn.sentinelle.semantique.Gravite;

/**
 * Recherche paginée des alertes (L3.8) : filtres, tri et regroupement par sujet sont faits par
 * PostgreSQL (index {@code ix_alerte_filtre}), pas en mémoire.
 */
@Component
public class AlerteRecherche {

  private final EntityManager em;

  public AlerteRecherche(EntityManager em) {
    this.em = em;
  }

  @Transactional(readOnly = true)
  public Page<Alerte> rechercher(
      UUID etablissementId,
      FiltreAlertes filtre,
      PerimetreAlertes perimetre,
      int page,
      int taille) {
    CriteriaBuilder cb = em.getCriteriaBuilder();

    CriteriaQuery<Long> compte = cb.createQuery(Long.class);
    Root<Alerte> rc = compte.from(Alerte.class);
    compte
        .select(cb.count(rc))
        .where(predicats(cb, compte, rc, etablissementId, filtre, perimetre));
    long total = em.createQuery(compte).getSingleResult();

    CriteriaQuery<Alerte> requete = cb.createQuery(Alerte.class);
    Root<Alerte> a = requete.from(Alerte.class);
    requete
        .select(a)
        .where(predicats(cb, requete, a, etablissementId, filtre, perimetre))
        .orderBy(ordre(cb, a, filtre.tri()));
    List<Alerte> contenu =
        em.createQuery(requete)
            .setFirstResult(Math.multiplyExact(page, taille))
            .setMaxResults(taille)
            .getResultList();
    return new PageImpl<>(contenu, PageRequest.of(page, taille), total);
  }

  private Predicate[] predicats(
      CriteriaBuilder cb,
      CriteriaQuery<?> requete,
      Root<Alerte> a,
      UUID etablissementId,
      FiltreAlertes filtre,
      PerimetreAlertes perimetre) {
    List<Predicate> p =
        new ArrayList<>(filtres(cb, requete, a, etablissementId, filtre, perimetre));
    if (filtre.regrouperParSujet()) {
      // Représentant du sujet : aucune autre alerte du même sujet, retenue par les mêmes filtres,
      // n'est plus grave (ou aussi grave avec un code plus petit).
      Subquery<Integer> mieux = requete.subquery(Integer.class);
      Root<Alerte> o = mieux.from(Alerte.class);
      List<Predicate> q =
          new ArrayList<>(filtres(cb, requete, o, etablissementId, filtre, perimetre));
      q.add(cb.equal(o.get("sujetIri"), a.get("sujetIri")));
      Expression<Integer> rangO = rangGravite(cb, o);
      Expression<Integer> rangA = rangGravite(cb, a);
      q.add(
          cb.or(
              cb.lessThan(rangO, rangA),
              cb.and(
                  cb.equal(rangO, rangA),
                  cb.lessThan(o.<String>get("code"), a.<String>get("code")))));
      mieux.select(cb.literal(1)).where(q.toArray(Predicate[]::new));
      p.add(cb.not(cb.exists(mieux)));
    }
    return p.toArray(Predicate[]::new);
  }

  private static List<Predicate> filtres(
      CriteriaBuilder cb,
      CriteriaQuery<?> requete,
      Root<Alerte> a,
      UUID etablissementId,
      FiltreAlertes f,
      PerimetreAlertes perimetre) {
    List<Predicate> p = new ArrayList<>();
    p.add(cb.equal(a.get("etablissementId"), etablissementId));
    // L5.2 : périmètre du rôle, dans la requête SQL (docs/07 §2).
    p.add(perimetre.<Alerte>specification().toPredicate(a, requete, cb));
    if (!f.codes().isEmpty()) {
      p.add(a.get("code").in(f.codes()));
    }
    if (f.volet() != null) {
      p.add(cb.like(a.get("code"), f.volet() + "%"));
    }
    if (!f.gravites().isEmpty()) {
      p.add(a.get("gravite").in(f.gravites()));
    }
    if (!f.statuts().isEmpty()) {
      p.add(a.get("statut").in(f.statuts()));
    }
    if (f.depuis() != null) {
      p.add(cb.greaterThanOrEqualTo(a.get("horodatageEvenement"), f.depuis()));
    }
    if (f.jusqua() != null) {
      p.add(cb.lessThan(a.get("horodatageEvenement"), f.jusqua()));
    }
    if (f.personneIri() != null) {
      p.add(cb.equal(a.get("personneIri"), f.personneIri()));
    }
    if (f.service() != null) {
      p.add(cb.equal(cb.lower(a.get("personneService")), f.service().toLowerCase(Locale.ROOT)));
    }
    return p;
  }

  private static List<Order> ordre(CriteriaBuilder cb, Root<Alerte> a, FiltreAlertes.Tri tri) {
    Order gravite = cb.asc(rangGravite(cb, a));
    Order sansDate =
        cb.asc(cb.selectCase().when(cb.isNull(a.get("horodatageEvenement")), 1).otherwise(0));
    Order recent = cb.desc(a.get("horodatageEvenement"));
    Order stable = cb.asc(a.get("id"));
    return switch (tri) {
      case GRAVITE -> List.of(gravite, sansDate, recent, cb.asc(a.get("code")), stable);
      case HORODATAGE -> List.of(sansDate, recent, gravite, cb.asc(a.get("code")), stable);
      case STATUT -> List.of(cb.asc(rangStatut(cb, a)), gravite, sansDate, recent, stable);
    };
  }

  /** 0 pour CRITIQUE, 3 pour FAIBLE. */
  private static Expression<Integer> rangGravite(CriteriaBuilder cb, Root<Alerte> a) {
    return cb.<Integer>selectCase()
        .when(cb.equal(a.get("gravite"), Gravite.CRITIQUE), 0)
        .when(cb.equal(a.get("gravite"), Gravite.ELEVEE), 1)
        .when(cb.equal(a.get("gravite"), Gravite.MOYENNE), 2)
        .otherwise(3);
  }

  private static Expression<Integer> rangStatut(CriteriaBuilder cb, Root<Alerte> a) {
    CriteriaBuilder.Case<Integer> cas = cb.selectCase();
    for (StatutAlerte s : StatutAlerte.values()) {
      cas = cas.when(cb.equal(a.get("statut"), s), s.ordinal());
    }
    return cas.otherwise(StatutAlerte.values().length);
  }
}
