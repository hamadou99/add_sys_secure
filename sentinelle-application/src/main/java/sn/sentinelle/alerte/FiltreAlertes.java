package sn.sentinelle.alerte;

import java.time.Instant;
import java.util.List;
import sn.sentinelle.semantique.Gravite;

/**
 * Critères de recherche des alertes (EF-REV-01, {@code GET /etablissements/{etab}/alertes}).
 *
 * @param codes codes de détection (vide = tous)
 * @param volet {@code A} ou {@code B}, ou {@code null}
 * @param gravites gravités (vide = toutes)
 * @param statuts statuts (vide = tous)
 * @param depuis horodatage de l'événement ≥, ou {@code null}
 * @param jusqua horodatage de l'événement &lt;, ou {@code null}
 * @param personneIri IRI de la personne concernée, ou {@code null}
 * @param service libellé du service de la personne (sans tenir compte de la casse), ou {@code null}
 * @param regrouperParSujet une seule alerte par sujet : la plus grave (puis le plus petit code)
 * @param tri {@link Tri}
 */
public record FiltreAlertes(
    List<String> codes,
    String volet,
    List<Gravite> gravites,
    List<StatutAlerte> statuts,
    Instant depuis,
    Instant jusqua,
    String personneIri,
    String service,
    boolean regrouperParSujet,
    Tri tri) {

  public FiltreAlertes {
    codes = codes == null ? List.of() : List.copyOf(codes);
    gravites = gravites == null ? List.of() : List.copyOf(gravites);
    statuts = statuts == null ? List.of() : List.copyOf(statuts);
    tri = tri == null ? Tri.GRAVITE : tri;
  }

  /** Aucun critère : toutes les alertes, triées par gravité. */
  public static FiltreAlertes tout() {
    return new FiltreAlertes(null, null, null, null, null, null, null, null, false, Tri.GRAVITE);
  }

  /** Ordre de la liste ; à égalité, l'événement le plus récent d'abord. */
  public enum Tri {
    /** Gravité décroissante. */
    GRAVITE,
    /** Événement le plus récent d'abord (sans horodatage en dernier). */
    HORODATAGE,
    /** Ordre du cycle de vie : nouvelles d'abord, closes en dernier. */
    STATUT
  }
}
