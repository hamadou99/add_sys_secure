package sn.sentinelle.ingestion;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.apache.jena.rdf.model.ModelFactory;
import sn.sentinelle.ingestion.ContexteIngestion.Entite;
import sn.sentinelle.ingestion.ValidateurLignes.LigneInvalide;
import sn.sentinelle.semantique.MagasinFaits;

/**
 * Traitement d'un fichier pivot : lecture en flux (L2.1), validation ligne à ligne et seuil de
 * rejet (L2.2), pseudonymisation (L2.3), mapping RDF (L2.4). Les références sont vérifiées dans le
 * {@link ContexteIngestion} (faits des lots précédents) ; les fichiers se déposent dans l'ordre de
 * {@link TypeFichier}.
 */
public final class IngesteurPivot {

  /** Taux de rejet au-delà duquel le fichier est refusé en bloc (EF-ING-03). */
  public static final double SEUIL_REJET_DEFAUT = 0.05;

  private final Pseudonymiseur pseudonymiseur;
  private final double seuilRejet;

  public IngesteurPivot(Pseudonymiseur pseudonymiseur) {
    this(pseudonymiseur, SEUIL_REJET_DEFAUT);
  }

  /**
   * @param seuilRejet taux de lignes rejetées toléré, entre 0 et 1 (0,05 = 5 %)
   */
  public IngesteurPivot(Pseudonymiseur pseudonymiseur, double seuilRejet) {
    if (!(seuilRejet >= 0 && seuilRejet <= 1)) {
      throw new IllegalArgumentException("Le seuil de rejet doit être compris entre 0 et 1.");
    }
    this.pseudonymiseur = pseudonymiseur;
    this.seuilRejet = seuilRejet;
  }

  /** Lit, valide et convertit un fichier ; le flux est fermé. */
  public ResultatIngestion ingerer(TypeFichier type, InputStream flux, ContexteIngestion contexte) {
    ValidateurLignes validateur = new ValidateurLignes(contexte, pseudonymiseur);
    List<LignePivot> valides = new ArrayList<>();
    List<Rejet> rejets = new ArrayList<>();
    int nbLignes = 0;
    try (Stream<LigneBrute> lignes = LecteurPivot.lire(type, flux)) {
      for (LigneBrute brute : (Iterable<LigneBrute>) lignes::iterator) {
        nbLignes++;
        try {
          valides.add(validateur.valider(type, brute));
        } catch (LigneInvalide e) {
          rejets.add(new Rejet(brute.numero(), e.getMessage()));
        }
      }
    } catch (FichierRefuseException e) {
      return refus(type, nbLignes, List.of(), e.motif());
    }
    if (type == TypeFichier.SERVICES) {
      verifierRattachements(valides, rejets, contexte);
    }
    rejets.sort(Comparator.comparingLong(Rejet::ligne));
    if (nbLignes > 0 && (double) rejets.size() / nbLignes > seuilRejet) {
      return refus(
          type,
          nbLignes,
          rejets,
          String.format(
              java.util.Locale.FRANCE,
              "Taux de rejet de %.1f %% (%d ligne(s) sur %d), au-delà du seuil de %.1f %% : fichier"
                  + " refusé en bloc.",
              100.0 * rejets.size() / nbLignes,
              rejets.size(),
              nbLignes,
              100.0 * seuilRejet));
    }
    return new ResultatIngestion(
        type,
        nbLignes,
        List.copyOf(rejets),
        rejets.isEmpty() ? StatutIngestion.IMPORTE : StatutIngestion.IMPORTE_AVEC_REJETS,
        null,
        new PivotRdfMapper(contexte).convertir(valides));
  }

  /**
   * Range le graphe d'un fichier accepté dans le magasin : remplacement pour un référentiel, ajout
   * pour des événements ({@link TypeFichier#mode()}). Rien n'est fait pour un fichier refusé.
   */
  public static void stocker(ResultatIngestion resultat, MagasinFaits magasin, String etab) {
    if (resultat.statut() == StatutIngestion.REFUSE) {
      return;
    }
    if (resultat.type().mode() == ModeStockage.REMPLACEMENT) {
      magasin.remplacerSujets(etab, resultat.modele());
    } else {
      magasin.ajouter(etab, resultat.modele());
    }
  }

  /**
   * {@code rattache_a} peut viser un service du même fichier, plus bas : vérifié une fois le
   * fichier lu, jusqu'à stabilité (le rejet d'un parent entraîne celui de ses unités).
   */
  private static void verifierRattachements(
      List<LignePivot> valides, List<Rejet> rejets, ContexteIngestion contexte) {
    boolean change = true;
    while (change) {
      change = false;
      Set<String> ids = new HashSet<>();
      valides.forEach(l -> ids.add(((LignePivot.Service) l).id()));
      for (var it = valides.iterator(); it.hasNext(); ) {
        LignePivot.Service s = (LignePivot.Service) it.next();
        String parent = s.rattacheA();
        if (parent != null && !ids.contains(parent) && !contexte.existe(Entite.SERVICE, parent)) {
          it.remove();
          rejets.add(
              new Rejet(
                  s.numero(),
                  ValidateurLignes.inconnue(Entite.SERVICE, parent, "rattache_a").getMessage()));
          change = true;
        }
      }
    }
  }

  private static ResultatIngestion refus(
      TypeFichier type, int nbLignes, List<Rejet> rejets, String motif) {
    return new ResultatIngestion(
        type,
        nbLignes,
        List.copyOf(rejets),
        StatutIngestion.REFUSE,
        motif,
        ModelFactory.createDefaultModel());
  }
}
