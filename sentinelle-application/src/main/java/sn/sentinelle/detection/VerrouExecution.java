package sn.sentinelle.detection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Une exécution à la fois par établissement (L3.6) : verrou consultatif PostgreSQL de session
 * ({@code pg_try_advisory_lock}), tenu par une connexion dédiée jusqu'à la fin de l'exécution. Le
 * verrou tombe avec la connexion si le processus s'arrête.
 */
@Component
public class VerrouExecution {

  /** Espace de clés des verrous d'exécution (« SENT »), premier argument du verrou. */
  static final int ESPACE = 0x53454E54;

  private static final Logger LOG = LoggerFactory.getLogger(VerrouExecution.class);

  private final DataSource source;

  public VerrouExecution(DataSource source) {
    this.source = source;
  }

  /** Prend le verrou de l'établissement, s'il est libre. */
  public Optional<Verrou> tenter(String codeEtablissement) {
    Connection connexion = null;
    try {
      connexion = source.getConnection();
      connexion.setAutoCommit(true);
      try (PreparedStatement requete =
          connexion.prepareStatement("select pg_try_advisory_lock(?, ?)")) {
        requete.setInt(1, ESPACE);
        requete.setInt(2, cle(codeEtablissement));
        try (ResultSet r = requete.executeQuery()) {
          if (r.next() && r.getBoolean(1)) {
            return Optional.of(new Verrou(connexion, codeEtablissement));
          }
        }
      }
      connexion.close();
      return Optional.empty();
    } catch (SQLException e) {
      fermer(connexion);
      throw new IllegalStateException("Verrou d'exécution indisponible", e);
    }
  }

  static int cle(String codeEtablissement) {
    return codeEtablissement.hashCode();
  }

  private static void fermer(Connection connexion) {
    if (connexion != null) {
      try {
        connexion.close();
      } catch (SQLException e) {
        LOG.warn("Cannot close lock connection", e);
      }
    }
  }

  /** Verrou pris ; {@link #close()} le libère et rend la connexion. */
  public static final class Verrou implements AutoCloseable {

    private final Connection connexion;
    private final String codeEtablissement;
    private boolean libere;

    private Verrou(Connection connexion, String codeEtablissement) {
      this.connexion = connexion;
      this.codeEtablissement = codeEtablissement;
    }

    @Override
    public synchronized void close() {
      if (libere) {
        return;
      }
      libere = true;
      try (PreparedStatement requete =
          connexion.prepareStatement("select pg_advisory_unlock(?, ?)")) {
        requete.setInt(1, ESPACE);
        requete.setInt(2, cle(codeEtablissement));
        requete.execute();
      } catch (SQLException e) {
        LOG.warn("Cannot release execution lock", e);
      } finally {
        fermer(connexion);
      }
    }
  }
}
