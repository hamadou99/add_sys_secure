package sn.sentinelle.detection;

import java.util.Map;
import sn.sentinelle.semantique.Gravite;

/**
 * Une détection telle qu'elle s'applique à un établissement : catalogue + paramètres de
 * l'établissement, valeurs par défaut comprises.
 *
 * @param regle ligne du catalogue
 * @param actif la détection est exécutée
 * @param gravite gravité effective (surcharge de l'établissement ou gravité du catalogue)
 * @param graviteSurchargee gravité imposée par l'établissement, ou {@code null}
 * @param parametres paramètres effectifs ({@code seuil}, {@code joursInactivite})
 */
public record ConfigurationRegle(
    RegleDetection regle,
    boolean actif,
    Gravite gravite,
    Gravite graviteSurchargee,
    Map<String, Object> parametres) {

  public ConfigurationRegle {
    parametres = Map.copyOf(parametres);
  }
}
