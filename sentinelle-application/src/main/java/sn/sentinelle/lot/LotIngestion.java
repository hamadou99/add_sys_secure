package sn.sentinelle.lot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Un fichier déposé et son traitement (table {@code lot_ingestion}, EF-ING-08). */
@Entity
@Table(name = "lot_ingestion")
public class LotIngestion {

  /** Nombre maximal de rejets détaillés conservés ; au-delà, seul le compteur augmente. */
  public static final int REJETS_DETAILLES_MAX = 1000;

  @Id private UUID id;

  @Column(name = "etablissement_id", nullable = false)
  private UUID etablissementId;

  @Enumerated(EnumType.STRING)
  @Column(name = "type_fichier", nullable = false, length = 40)
  private TypeLot type;

  @Column(name = "nom_fichier", nullable = false)
  private String nomFichier;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "empreinte_sha256", nullable = false, length = 64)
  private String empreinteSha256;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private StatutLot statut;

  @Column(name = "nb_lignes")
  private Integer nbLignes;

  @Column(name = "nb_rejets")
  private Integer nbRejets;

  @Column(name = "nb_triplets")
  private Integer nbTriplets;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "rapport_qualite")
  private List<ViolationLot> rapportQualite;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "rejets")
  private List<RejetLot> rejets;

  @Column(name = "depose_par", nullable = false, length = 120)
  private String deposePar;

  @Column(name = "recu_le", nullable = false)
  private Instant recuLe;

  @Column(name = "termine_le")
  private Instant termineLe;

  protected LotIngestion() {}

  public LotIngestion(
      UUID etablissementId, TypeLot type, String nomFichier, String empreinte, String deposePar) {
    this.id = UUID.randomUUID();
    this.etablissementId = etablissementId;
    this.type = type;
    this.empreinteSha256 = empreinte;
    recevoir(nomFichier, deposePar);
  }

  /** (Re)met le lot à l'état reçu : nouveau dépôt d'un fichier précédemment refusé ou en échec. */
  public final void recevoir(String nomFichier, String deposePar) {
    this.nomFichier = nomFichier;
    this.deposePar = deposePar;
    this.statut = StatutLot.RECU;
    this.recuLe = Instant.now();
    this.termineLe = null;
    this.nbLignes = null;
    this.nbRejets = null;
    this.nbTriplets = null;
    this.rejets = null;
    this.rapportQualite = null;
  }

  public void demarrer() {
    this.statut = StatutLot.EN_COURS;
  }

  /** Fin du traitement : statut, compteurs, rejets (tronqués à {@link #REJETS_DETAILLES_MAX}). */
  public void terminer(
      StatutLot statut,
      int nbLignes,
      int nbRejets,
      long nbTriplets,
      List<RejetLot> rejets,
      List<ViolationLot> rapportQualite) {
    this.statut = statut;
    this.nbLignes = nbLignes;
    this.nbRejets = nbRejets;
    this.nbTriplets = Math.toIntExact(nbTriplets);
    this.rejets = new ArrayList<>(rejets.subList(0, Math.min(rejets.size(), REJETS_DETAILLES_MAX)));
    this.rapportQualite = new ArrayList<>(rapportQualite);
    this.termineLe = Instant.now();
  }

  /** Erreur technique pendant le traitement ; le message est conservé comme rejet de fichier. */
  public void echouer(String message) {
    this.statut = StatutLot.ECHEC;
    this.rejets = List.of(new RejetLot(0, message));
    this.termineLe = Instant.now();
  }

  public UUID getId() {
    return id;
  }

  public UUID getEtablissementId() {
    return etablissementId;
  }

  public TypeLot getType() {
    return type;
  }

  public String getNomFichier() {
    return nomFichier;
  }

  public String getEmpreinteSha256() {
    return empreinteSha256;
  }

  public StatutLot getStatut() {
    return statut;
  }

  public Integer getNbLignes() {
    return nbLignes;
  }

  public Integer getNbRejets() {
    return nbRejets;
  }

  public Integer getNbTriplets() {
    return nbTriplets;
  }

  public List<ViolationLot> getRapportQualite() {
    return rapportQualite == null ? List.of() : rapportQualite;
  }

  public List<RejetLot> getRejets() {
    return rejets == null ? List.of() : rejets;
  }

  public String getDeposePar() {
    return deposePar;
  }

  public Instant getRecuLe() {
    return recuLe;
  }

  public Instant getTermineLe() {
    return termineLe;
  }
}
