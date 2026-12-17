package sn.sentinelle.detection;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.sentinelle.etablissement.Etablissement;
import sn.sentinelle.etablissement.EtablissementService;
import sn.sentinelle.semantique.ActifsSemantiques;
import sn.sentinelle.semantique.DefinitionDetection;
import sn.sentinelle.semantique.Gravite;
import sn.sentinelle.web.IntrouvableException;
import sn.sentinelle.web.InvalideException;

/**
 * Paramètres des détections par établissement (EF-DET-05, EF-ADM-02). Les paramètres réglables
 * dépendent des variables de la requête ({@code docs/05} §2) : {@code seuil} pour une requête qui
 * utilise {@code ?seuil}, {@code joursInactivite} pour une requête qui utilise {@code ?dateLimite}.
 */
@Service
public class RegleService {

  public static final String SEUIL = "seuil";
  public static final String JOURS_INACTIVITE = "joursInactivite";
  public static final int SEUIL_DEFAUT = 50;
  public static final int JOURS_INACTIVITE_DEFAUT = 90;

  private final RegleDetectionRepository regles;
  private final ParametreDetectionRepository parametres;
  private final EtablissementService etablissements;
  private final ActifsSemantiques actifs;

  public RegleService(
      RegleDetectionRepository regles,
      ParametreDetectionRepository parametres,
      EtablissementService etablissements,
      ActifsSemantiques actifs) {
    this.regles = regles;
    this.parametres = parametres;
    this.etablissements = etablissements;
    this.actifs = actifs;
  }

  /**
   * Catalogue des détections présentes dans {@code ontology/}, avec les réglages de
   * l'établissement.
   */
  @Transactional(readOnly = true)
  public List<ConfigurationRegle> lister(String codeEtablissement) {
    return configurations(etablissements.trouver(codeEtablissement).getId());
  }

  /** Configurations effectives, par code croissant. */
  @Transactional(readOnly = true)
  public List<ConfigurationRegle> configurations(UUID etablissementId) {
    Map<String, ParametreDetection> reglages = new LinkedHashMap<>();
    parametres.findByEtablissementId(etablissementId).forEach(p -> reglages.put(p.getCode(), p));
    return regles.findAllByOrderByCodeAsc().stream()
        .filter(r -> actifs.detections().containsKey(r.getCode()))
        .map(r -> configuration(r, reglages.get(r.getCode())))
        .toList();
  }

  /**
   * Modifie l'activation, la gravité ou les paramètres d'une détection ; une valeur {@code null}
   * laisse le réglage inchangé. Les paramètres fournis remplacent les précédents.
   *
   * @throws InvalideException si un paramètre est inconnu pour cette détection ou n'est pas un
   *     entier strictement positif
   */
  @Transactional
  public ConfigurationRegle modifier(
      String codeEtablissement,
      String code,
      Boolean actif,
      Gravite gravite,
      Map<String, Object> nouveauxParametres) {
    Etablissement etab = etablissements.trouver(codeEtablissement);
    RegleDetection regle =
        regles
            .findById(code)
            .filter(r -> actifs.detections().containsKey(r.getCode()))
            .orElseThrow(() -> new IntrouvableException("Détection inconnue : " + code));
    ParametreDetection reglage =
        parametres
            .findById(new ParametreDetection.Cle(etab.getId(), code))
            .orElseGet(() -> new ParametreDetection(etab.getId(), code));
    if (actif != null) {
      reglage.setActif(actif);
    }
    if (gravite != null) {
      reglage.setGravite(gravite);
    }
    if (nouveauxParametres != null) {
      reglage.setParametres(valider(code, nouveauxParametres));
    }
    return configuration(regle, parametres.save(reglage));
  }

  private Map<String, Object> valider(String code, Map<String, Object> valeurs) {
    Set<String> admis = parametresReglables(actifs.detection(code));
    Map<String, Object> valides = new LinkedHashMap<>();
    for (Map.Entry<String, Object> e : valeurs.entrySet()) {
      if (!admis.contains(e.getKey())) {
        throw new InvalideException(
            "Paramètre « " + e.getKey() + " » inconnu pour " + code + " ; admis : " + admis + ".");
      }
      if (!(e.getValue() instanceof Number n)
          || n.doubleValue() != Math.floor(n.doubleValue())
          || n.longValue() < 1
          || n.longValue() > Integer.MAX_VALUE) {
        throw new InvalideException(
            "Le paramètre « " + e.getKey() + " » doit être un entier strictement positif.");
      }
      valides.put(e.getKey(), n.intValue());
    }
    return valides;
  }

  /** Paramètres qu'un établissement peut régler pour une détection. */
  static Set<String> parametresReglables(DefinitionDetection detection) {
    Set<String> admis = new java.util.TreeSet<>();
    if (detection.parametres().contains("seuil")) {
      admis.add(SEUIL);
    }
    if (detection.parametres().contains("dateLimite")) {
      admis.add(JOURS_INACTIVITE);
    }
    return admis;
  }

  private ConfigurationRegle configuration(RegleDetection regle, ParametreDetection reglage) {
    Map<String, Object> effectifs = new LinkedHashMap<>();
    for (String nom : parametresReglables(actifs.detection(regle.getCode()))) {
      effectifs.put(nom, nom.equals(SEUIL) ? SEUIL_DEFAUT : JOURS_INACTIVITE_DEFAUT);
    }
    boolean actif = true;
    Gravite surcharge = null;
    if (reglage != null) {
      actif = reglage.isActif();
      surcharge = reglage.getGravite();
      effectifs.putAll(reglage.getParametres());
    }
    return new ConfigurationRegle(
        regle,
        actif,
        surcharge == null ? regle.getGraviteDefaut() : surcharge,
        surcharge,
        effectifs);
  }
}
