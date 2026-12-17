import { useState } from 'react';
import s from './Admin.module.css';
import { useExecutions, useLancerExecution } from '../../api/hooks';
import type { Schemas } from '../../api/client';
import { useEtab } from '../../lib/etablissement';
import { useIdentite } from '../../auth/Auth';
import { peut } from '../../lib/roles';
import { LIBELLE_STATUT_EXECUTION, dateHeure, depuis, duree, nombre } from '../../lib/format';
import { Bouton, Carte, Chargement, Code, EnTetePage, Erreur, Message, Vide, cx } from '../../ui/primitives';
import { Icone } from '../../ui/Icone';
import { StatutLot } from './Lots';

function total(e: Schemas['Execution']) {
  if (e.debut && e.fin) return new Date(e.fin).getTime() - new Date(e.debut).getTime();
  return null;
}

export function Executions() {
  const etab = useEtab();
  const { roles } = useIdentite();
  const q = useExecutions(etab);
  const lancer = useLancerExecution(etab);
  const [ouverte, setOuverte] = useState<string | null>(null);
  const enCours = q.data?.some((e) => e.statut === 'EN_COURS');

  return (
    <>
      <EnTetePage
        surtitre="Administration"
        titre={
          <>
            Exécutions de <em>détection</em>
          </>
        }
        chapeau="Une exécution applique les règles d’inférence au graphe, lance les quinze détections actives et rapproche leurs résultats des alertes existantes."
        actions={
          peut(roles, 'lancerExecution') && (
            <Bouton variante="accent" icone="lecture" onClick={() => lancer.mutate()} occupe={lancer.isPending || enCours}>
              {enCours ? 'Exécution en cours…' : 'Lancer une exécution'}
            </Bouton>
          )
        }
      />
      {lancer.isError && (
        <div style={{ marginBottom: 20 }}>
          <Message type="erreur">{lancer.error.message}</Message>
        </div>
      )}
      <Carte corps={false}>
        {q.isPending ? (
          <div style={{ padding: 24 }}>
            <Chargement lignes={5} />
          </div>
        ) : q.isError ? (
          <Erreur erreur={q.error} reessayer={() => void q.refetch()} />
        ) : q.data.length === 0 ? (
          <Vide titre="Aucune exécution">Déposez les données puis lancez une première exécution.</Vide>
        ) : (
          <div>
            {q.data.map((e) => {
              const ouvert = ouverte === e.id;
              const rapport = e.rapport;
              const durees = Object.entries(rapport?.dureesMs ?? {}).sort((a, b) => b[1] - a[1]);
              const max = Math.max(1, ...durees.map(([, v]) => v));
              const parCode = Object.entries(rapport?.alertesParCode ?? {}).sort(([a], [b]) => a.localeCompare(b));
              const nouvelles = parCode.reduce((a, [, c]) => a + (c.nouvelles ?? 0), 0);
              return (
                <div key={e.id}>
                  <button type="button" className={s.execution} aria-expanded={ouvert} onClick={() => setOuverte(ouvert ? null : (e.id ?? null))}>
                    <StatutLot statut={e.statut} libelle={LIBELLE_STATUT_EXECUTION[e.statut ?? '']} />
                    <span>
                      <strong>{dateHeure(e.debut)}</strong>{' '}
                      <span style={{ color: 'var(--encre-3)', fontSize: 'var(--t-s)' }}>
                        · {depuis(e.debut)} · par {e.declencheePar}
                      </span>
                    </span>
                    <span className="chiffres" style={{ fontSize: 'var(--t-s)', color: 'var(--encre-2)' }}>
                      {nouvelles} nouvelle{nouvelles > 1 ? 's' : ''} · {duree(total(e))}
                    </span>
                    <Icone nom="chevronBas" style={{ transform: ouvert ? 'rotate(180deg)' : 'none', transition: 'transform 160ms' }} />
                  </button>
                  {ouvert && (
                    <div className={s.rapport}>
                      <section>
                        <h3 style={{ fontSize: 'var(--t-l)', marginBottom: 12 }}>Durée par étape</h3>
                        {rapport?.erreur && <Message type="erreur">{rapport.erreur}</Message>}
                        <div className={s.etapes}>
                          {durees.map(([k, v]) => (
                            <div key={k} className={s.etapeDuree}>
                              <code title={k}>{k}</code>
                              <span className={s.dureePiste}>
                                <span className={s.dureeValeur} style={{ width: `${(v / max) * 100}%` }} />
                              </span>
                              <span className="chiffres" style={{ textAlign: 'right' }}>
                                {duree(v)}
                              </span>
                            </div>
                          ))}
                        </div>
                        <p style={{ marginTop: 12, fontSize: 'var(--t-s)', color: 'var(--encre-3)' }}>
                          {nombre(rapport?.triplets)} triplets après inférence.
                        </p>
                      </section>
                      <section>
                        <h3 style={{ fontSize: 'var(--t-l)', marginBottom: 12 }}>Alertes par détection</h3>
                        <div className={s.compteurs}>
                          {parCode.map(([code, c]) => (
                            <div key={code} className={cx(s.compteur)}>
                              <Code code={code} />
                              <b className="chiffres">{c.nouvelles ?? 0}</b>
                              <span>nouv. · {c.existantes ?? 0} exist.</span>
                            </div>
                          ))}
                        </div>
                      </section>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </Carte>
    </>
  );
}
