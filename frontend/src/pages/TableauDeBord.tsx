import { Link } from 'react-router-dom';
import s from './TableauDeBord.module.css';
import { useTableauDeBord, useEtablissements } from '../api/hooks';
import { useEtab } from '../lib/etablissement';
import {
  GRAVITES,
  LIBELLE_GRAVITE,
  LIBELLE_STATUT_EXECUTION,
  dateHeure,
  depuis,
  duree,
  heures,
  jourLong,
  nombre,
  pourcent,
} from '../lib/format';
import { BadgeGravite, Carte, Chargement, Code, EnTetePage, Erreur, Vide, cx } from '../ui/primitives';
import { Courbe } from '../ui/Courbe';
import { useIdentite } from '../auth/Auth';
import { peut } from '../lib/roles';

export function TableauDeBord() {
  const etab = useEtab();
  const { roles } = useIdentite();
  const q = useTableauDeBord(etab, 30);
  const etabs = useEtablissements();
  const nomEtab = etabs.data?.find((e) => e.code === etab)?.nom ?? etab;

  const ouvertes = q.data?.ouvertesParGravite ?? {};
  const total = GRAVITES.reduce((a, g) => a + (ouvertes[g] ?? 0), 0);
  const critiques = ouvertes.CRITIQUE ?? 0;
  const volets = q.data?.ouvertesParVolet ?? {};
  const execution = q.data?.derniereExecution;
  const tauxFp = Object.entries(q.data?.tauxFauxPositifsParCode ?? {});
  const dureeTotale = execution?.rapport?.dureesMs
    ? Object.values(execution.rapport.dureesMs).reduce((a, b) => a + b, 0)
    : null;

  return (
    <>
      <EnTetePage
        surtitre={`${nomEtab} · ${jourLong(new Date())}`}
        titre={
          <>
            Ce qui demande <em>votre regard</em>
          </>
        }
        chapeau={
          q.isSuccess
            ? total === 0
              ? 'Aucune alerte ouverte dans votre périmètre. La veille continue.'
              : `${nombre(total)} alerte${total > 1 ? 's' : ''} ouverte${total > 1 ? 's' : ''} dans votre périmètre${critiques ? `, dont ${critiques} critique${critiques > 1 ? 's' : ''}` : ''}.`
            : 'Synthèse des alertes ouvertes, de leur traitement et de la dernière détection.'
        }
      />

      {q.isPending ? (
        <div className={s.grille}>
          <Carte className={s.heros}>
            <Chargement lignes={5} />
          </Carte>
          <Carte className={s.volets}>
            <Chargement lignes={5} />
          </Carte>
        </div>
      ) : q.isError ? (
        <Carte>
          <Erreur erreur={q.error} reessayer={() => void q.refetch()} />
        </Carte>
      ) : (
        <div className={s.grille}>
          <Carte titre="Alertes ouvertes" className={s.heros}>
            <div className={s.chiffreHeros}>
              <strong className="chiffres">{nombre(total)}</strong>
              <span>à examiner</span>
            </div>
            <div className={s.barre} role="img" aria-label={GRAVITES.map((g) => `${LIBELLE_GRAVITE[g]} : ${ouvertes[g] ?? 0}`).join(', ')}>
              {GRAVITES.filter((g) => (ouvertes[g] ?? 0) > 0).map((g) => (
                <span key={g} className={cx(s.segment, s[`seg-${g}`])} style={{ flexGrow: ouvertes[g] }} />
              ))}
            </div>
            <div className={s.gravites}>
              {GRAVITES.map((g) => (
                <Link key={g} to={`/alertes?gravite=${g}&statut=ouvertes`} className={s.gravite}>
                  <b className="chiffres">{ouvertes[g] ?? 0}</b>
                  <BadgeGravite gravite={g} />
                </Link>
              ))}
            </div>
          </Carte>

          <Carte titre="Par volet" className={s.volets}>
            <Link to="/alertes?volet=A&statut=ouvertes" className={s.volet}>
              <span className={s.voletLettre}>A</span>
              <span>
                <span className={s.voletNom}>Accès aux dossiers</span>
                <br />
                <span className={s.voletSous}>relation de soin, bris de glace, sensibles</span>
              </span>
              <span className={s.voletChiffre}>{volets.A ?? 0}</span>
            </Link>
            <Link to="/alertes?volet=B&statut=ouvertes" className={s.volet}>
              <span className={cx(s.voletLettre, s.voletLettreB)}>B</span>
              <span>
                <span className={s.voletNom}>Identités et privilèges</span>
                <br />
                <span className={s.voletSous}>comptes, rôles, sessions à privilèges</span>
              </span>
              <span className={s.voletChiffre}>{volets.B ?? 0}</span>
            </Link>
          </Carte>

          <Carte titre="Tendance sur 30 jours" className={s.tendance}>
            <Courbe points={(q.data.tendance ?? []).map((t) => ({ jour: t.jour ?? '', nouvelles: t.nouvelles ?? 0, cloturees: t.cloturees ?? 0 }))} />
          </Carte>

          <div className={s.cote}>
            <Carte titre="Délai médian de traitement">
              <div className={s.indicateur}>
                <strong>{heures(q.data.delaiMedianTraitementHeures)}</strong>
                <p>
                  {q.data.delaiMedianTraitementHeures == null
                    ? 'Aucune clôture sur la période.'
                    : 'de la première détection à la clôture, sur 30 jours.'}
                </p>
              </div>
            </Carte>
            <Carte
              titre="Dernière détection"
              action={peut(roles, 'executions') ? <Link to="/administration/executions">Historique</Link> : undefined}
            >
              {execution ? (
                <div className={s.execution}>
                  <span className={s.executionEtat}>
                    <span
                      className={cx(
                        s.pastille,
                        execution.statut === 'ECHEC' && s.pastilleEchec,
                        execution.statut === 'EN_COURS' && s.pastilleCours,
                      )}
                      aria-hidden="true"
                    />
                    {LIBELLE_STATUT_EXECUTION[execution.statut ?? ''] ?? execution.statut} · {depuis(execution.debut)}
                  </span>
                  <dl className={s.faits}>
                    <dt>Début</dt>
                    <dd>{dateHeure(execution.debut)}</dd>
                    <dt>Durée</dt>
                    <dd>{duree(dureeTotale)}</dd>
                    <dt>Triplets</dt>
                    <dd>{nombre(execution.rapport?.triplets)}</dd>
                    <dt>Par</dt>
                    <dd>{execution.declencheePar}</dd>
                  </dl>
                </div>
              ) : (
                <p style={{ color: 'var(--encre-3)' }}>Aucune exécution pour l’instant.</p>
              )}
            </Carte>
          </div>

          <Carte titre="Taux de faux positifs par détection" className={s.fp}>
            {tauxFp.length === 0 ? (
              <Vide titre="Pas encore de recul">
                Le taux apparaît dès qu’une alerte est close avec une qualification. Il aide à régler
                les seuils des détections trop bavardes.
              </Vide>
            ) : (
              <div className={s.listeFp}>
                {tauxFp.map(([code, taux]) => (
                  <div key={code} className={s.fpLigne}>
                    <Code code={code} />
                    <span className={s.fpPiste} role="img" aria-label={`${code} : ${pourcent(taux)} de faux positifs`}>
                      <span className={s.fpValeur} style={{ width: `${Math.max(2, taux * 100)}%` }} />
                    </span>
                    <span className="chiffres" style={{ textAlign: 'right' }}>
                      {pourcent(taux)}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </Carte>
        </div>
      )}
    </>
  );
}
