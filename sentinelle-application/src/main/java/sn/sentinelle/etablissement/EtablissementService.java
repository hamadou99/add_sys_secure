package sn.sentinelle.etablissement;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.sentinelle.ingestion.Pseudonymiseur;
import sn.sentinelle.web.ConflitException;
import sn.sentinelle.web.IntrouvableException;
import sn.sentinelle.web.InvalideException;

/** Établissements (L3.3, EF-ADM-01). */
@Service
public class EtablissementService {

  public static final String FUSEAU_DEFAUT = "Africa/Dakar";
  public static final int CONSERVATION_DEFAUT_MOIS = 24;

  private final EtablissementRepository depot;
  private final ChiffrementCles chiffrement;

  public EtablissementService(EtablissementRepository depot, ChiffrementCles chiffrement) {
    this.depot = depot;
    this.chiffrement = chiffrement;
  }

  /**
   * Crée un établissement et sa clé de pseudonymisation, générée au hasard et stockée chiffrée.
   *
   * @throws ConflitException si le code existe déjà
   * @throws InvalideException si le fuseau ou la durée de conservation sont invalides
   */
  @Transactional
  public Etablissement creer(String code, String nom, String fuseau, Integer conservationMois) {
    String zone = fuseau == null || fuseau.isBlank() ? FUSEAU_DEFAUT : fuseau;
    try {
      ZoneId.of(zone);
    } catch (DateTimeException e) {
      throw new InvalideException("Fuseau horaire inconnu : " + zone);
    }
    int conservation = conservationMois == null ? CONSERVATION_DEFAUT_MOIS : conservationMois;
    if (conservation < 1) {
      throw new InvalideException("La durée de conservation doit être d'au moins un mois.");
    }
    if (depot.existsByCode(code)) {
      throw new ConflitException("L'établissement « " + code + " » existe déjà.");
    }
    byte[] cle = chiffrement.genererCle();
    return depot.save(
        new Etablissement(code, nom, zone, conservation, chiffrement.chiffrer(cle, code)));
  }

  @Transactional(readOnly = true)
  public List<Etablissement> lister() {
    return depot.findAllByOrderByCodeAsc();
  }

  /**
   * @throws IntrouvableException si l'établissement n'existe pas
   */
  @Transactional(readOnly = true)
  public Etablissement trouver(String code) {
    return depot
        .findByCode(code)
        .orElseThrow(() -> new IntrouvableException("Établissement inconnu : " + code));
  }

  /** Pseudonymiseur de l'établissement, avec sa clé déchiffrée. */
  public Pseudonymiseur pseudonymiseur(Etablissement etablissement) {
    return new Pseudonymiseur(
        chiffrement.dechiffrer(etablissement.getClePseudoChiffree(), etablissement.getCode()));
  }
}
