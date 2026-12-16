package sn.sentinelle.semantique;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.jena.rdf.model.RDFNode;

/**
 * Une ligne de résultat d'une détection (contrat de sortie, docs/05 §2).
 *
 * @param code code de la détection
 * @param sujet IRI de l'entité signalée (obligatoire, clé de dédoublonnage)
 * @param personne IRI de la personne concernée, ou {@code null}
 * @param horodatage instant de l'événement, ou {@code null} ; un {@code xsd:dateTime} sans fuseau
 *     est lu en UTC
 * @param details explication en français (obligatoire)
 * @param variables toutes les variables liées de la ligne, dans l'ordre de la projection
 */
public record ResultatDetection(
    String code,
    String sujet,
    String personne,
    Instant horodatage,
    String details,
    Map<String, RDFNode> variables) {

  public ResultatDetection {
    variables = Collections.unmodifiableMap(new LinkedHashMap<>(variables));
  }
}
