import { useRef, useState } from 'react';
import type { DragEvent } from 'react';
import s from './Admin.module.css';
import { useDeposer, useLot, useLots } from '../../api/hooks';
import { useEtab } from '../../lib/etablissement';
import { useIdentite } from '../../auth/Auth';
import { peut } from '../../lib/roles';
import {
  LIBELLE_STATUT_LOT,
  ORDRE_DEPOT,
  dateHeure,
  depuis,
  nombre,
  typeDepuisNom,
} from '../../lib/format';
import type { TypeFichier } from '../../lib/format';
import {
  Bouton,
  Carte,
  Chargement,
  Dialogue,
  EnTetePage,
  Erreur,
  Message,
  Vide,
  classesTableau,
  cx,
} from '../../ui/primitives';
import { Icone } from '../../ui/Icone';

interface EnAttente {
  fichier: File;
  type: TypeFichier | '';
  etat: 'pret' | 'envoi' | 'envoye' | 'erreur';
  message?: string;
}

const TYPES: TypeFichier[] = [...ORDRE_DEPOT.map((o) => o.type), 'FHIR_AUDITEVENT'];
const LIBELLE_TYPE: Record<string, string> = {
  ...Object.fromEntries(ORDRE_DEPOT.map((o) => [o.type, o.libelle])),
  FHIR_AUDITEVENT: 'FHIR AuditEvent',
};

export function StatutLot({ statut, libelle }: { statut?: string; libelle?: string }) {
  return (
    <span className={cx(s.statutLot, s[`lot-${statut}`])}>
      {libelle ?? LIBELLE_STATUT_LOT[statut ?? ''] ?? statut}
    </span>
  );
}

export function Lots() {
  const etab = useEtab();
  const { roles } = useIdentite();
  const [page, setPage] = useState(0);
  const lots = useLots(etab, page);
  const deposer = useDeposer(etab);
  const [file, setFile] = useState<EnAttente[]>([]);
  const [survol, setSurvol] = useState(false);
  const [ouvert, setOuvert] = useState<string | null>(null);
  const entree = useRef<HTMLInputElement>(null);
  const peutDeposer = peut(roles, 'deposer');

  const importes = new Set(
    (lots.data?.contenu ?? [])
      .filter((l) => l.statut === 'IMPORTE' || l.statut === 'IMPORTE_AVEC_REJETS')
      .map((l) => l.type),
  );

  const ajouter = (fichiers: FileList | null) => {
    if (!fichiers) return;
    const nouveaux: EnAttente[] = [...fichiers].map((f) => ({ fichier: f, type: typeDepuisNom(f.name) ?? '', etat: 'pret' }));
    // Ordre recommandé : référentiels d'abord, événements ensuite.
    setFile((f) =>
      [...f, ...nouveaux].sort((a, b) => TYPES.indexOf(a.type as TypeFichier) - TYPES.indexOf(b.type as TypeFichier)),
    );
  };

  const envoyerTout = async () => {
    for (let i = 0; i < file.length; i++) {
      const e = file[i];
      if (!e || e.etat === 'envoye' || !e.type) continue;
      setFile((f) => f.map((x, j) => (j === i ? { ...x, etat: 'envoi' } : x)));
      try {
        await deposer.mutateAsync({ type: e.type, fichier: e.fichier });
        setFile((f) => f.map((x, j) => (j === i ? { ...x, etat: 'envoye' } : x)));
      } catch (err) {
        setFile((f) => f.map((x, j) => (j === i ? { ...x, etat: 'erreur', message: (err as Error).message } : x)));
      }
    }
  };

  const surDepot = (e: DragEvent) => {
    e.preventDefault();
    setSurvol(false);
    ajouter(e.dataTransfer.files);
  };
  const total = lots.data?.total ?? 0;

  return (
    <>
      <EnTetePage
        surtitre="Administration"
        titre={
          <>
            Lots de <em>données</em>
          </>
        }
        chapeau="Déposez les extractions au format pivot. Chaque fichier est vérifié ligne à ligne, converti en graphe et contrôlé par les formes de qualité."
      />
      {peutDeposer && (
        <div className={s.deuxColonnes}>
          <Carte titre="Déposer des fichiers">
            <div
              className={cx(s.depot, survol && s.depotActif)}
              onDragOver={(e) => {
                e.preventDefault();
                setSurvol(true);
              }}
              onDragLeave={() => setSurvol(false)}
              onDrop={surDepot}
            >
              <span className={s.depotIcone}>
                <Icone nom="televerser" taille={30} />
              </span>
              <p className={s.depotTitre}>Glissez vos fichiers ici</p>
              <p className={s.depotAide}>CSV pivot (UTF-8, séparateur « ; ») ou FHIR AuditEvent en JSON. 500 Mo au plus.</p>
              <Bouton icone="ajout" onClick={() => entree.current?.click()}>
                Choisir des fichiers
              </Bouton>
              <input
                ref={entree}
                type="file"
                multiple
                accept=".csv,.json,.ndjson,text/csv,application/json"
                className="visuellement-cache"
                tabIndex={-1}
                aria-hidden="true"
                onChange={(e) => {
                  ajouter(e.target.files);
                  e.target.value = '';
                }}
              />
            </div>
            {file.length > 0 && (
              <>
                <div className={s.file}>
                  {file.map((e, i) => (
                    <div key={`${e.fichier.name}-${i}`} className={s.fichier}>
                      <span>
                        <strong>{e.fichier.name}</strong>
                        <br />
                        <span style={{ color: 'var(--encre-3)' }}>{nombre(Math.ceil(e.fichier.size / 1024))} Ko</span>
                        {e.message && <span style={{ color: 'var(--danger)', display: 'block' }}>{e.message}</span>}
                      </span>
                      <select
                        aria-label={`Type de ${e.fichier.name}`}
                        className={s.gravitesSelect}
                        value={e.type}
                        disabled={e.etat !== 'pret' && e.etat !== 'erreur'}
                        onChange={(ev) => setFile((f) => f.map((x, j) => (j === i ? { ...x, type: ev.target.value as TypeFichier } : x)))}
                      >
                        <option value="">Type à choisir…</option>
                        {TYPES.map((t) => (
                          <option key={t} value={t}>
                            {LIBELLE_TYPE[t]}
                          </option>
                        ))}
                      </select>
                      <span>
                        {e.etat === 'envoye' ? (
                          <StatutLot statut="IMPORTE" />
                        ) : e.etat === 'envoi' ? (
                          <StatutLot statut="EN_COURS" />
                        ) : e.etat === 'erreur' ? (
                          <StatutLot statut="REFUSE" />
                        ) : (
                          <Bouton variante="discret" petit icone="croix" aria-label={`Retirer ${e.fichier.name}`} onClick={() => setFile((f) => f.filter((_, j) => j !== i))} />
                        )}
                      </span>
                    </div>
                  ))}
                </div>
                <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 16 }}>
                  <Bouton variante="discret" onClick={() => setFile([])}>
                    Vider
                  </Bouton>
                  <Bouton
                    variante="principal"
                    icone="televerser"
                    onClick={() => void envoyerTout()}
                    occupe={deposer.isPending}
                    disabled={file.some((e) => !e.type) || file.every((e) => e.etat === 'envoye')}
                  >
                    Déposer dans l’ordre
                  </Bouton>
                </div>
              </>
            )}
          </Carte>
          <Carte titre="Ordre de dépôt recommandé">
            <ol className={s.ordre}>
              {ORDRE_DEPOT.map((o) => (
                <li key={o.type} className={cx(s.etape, importes.has(o.type) && s.etapeFaite)}>
                  <span>
                    <span className={s.etapeNom}>{o.libelle}</span>
                    <br />
                    <span className={s.etapeFichier}>{o.fichier}</span>
                  </span>
                  {importes.has(o.type) && <span className="visuellement-cache">déjà importé</span>}
                </li>
              ))}
            </ol>
          </Carte>
        </div>
      )}

      <Carte titre="Historique des lots" corps={false}>
        <div style={{ paddingTop: 12 }}>
          {lots.isPending ? (
            <div style={{ padding: 24 }}>
              <Chargement lignes={5} />
            </div>
          ) : lots.isError ? (
            <Erreur erreur={lots.error} reessayer={() => void lots.refetch()} />
          ) : total === 0 ? (
            <Vide titre="Aucun lot déposé">Commencez par les référentiels : services, catégories, rôles.</Vide>
          ) : (
            <div className={classesTableau.conteneur}>
              <table className={classesTableau.tableau}>
                <caption className="visuellement-cache">Lots déposés</caption>
                <thead>
                  <tr>
                    <th scope="col">Fichier</th>
                    <th scope="col">Type</th>
                    <th scope="col">Statut</th>
                    <th scope="col">Lignes</th>
                    <th scope="col">Rejets</th>
                    <th scope="col">Reçu</th>
                    <th scope="col">Par</th>
                  </tr>
                </thead>
                <tbody>
                  {lots.data.contenu?.map((l) => (
                    <tr key={l.id} className={s.cliquable} onClick={() => setOuvert(l.id ?? null)}>
                      <td>
                        <button type="button" onClick={() => setOuvert(l.id ?? null)} style={{ all: 'unset', cursor: 'pointer', fontWeight: 600 }}>
                          {l.nomFichier}
                        </button>
                      </td>
                      <td>{LIBELLE_TYPE[l.type ?? ''] ?? l.type}</td>
                      <td>
                        <StatutLot statut={l.statut} />
                      </td>
                      <td className="chiffres">{nombre(l.nbLignes)}</td>
                      <td className="chiffres">{nombre(l.nbRejets)}</td>
                      <td className="chiffres" title={dateHeure(l.recuLe)}>
                        {depuis(l.recuLe)}
                      </td>
                      <td>{l.deposePar}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {total > 25 && (
            <div style={{ display: 'flex', justifyContent: 'space-between', padding: '12px 24px', borderTop: '1px solid var(--ligne)' }}>
              <Bouton petit disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
                Précédents
              </Bouton>
              <Bouton petit disabled={(page + 1) * 25 >= total} onClick={() => setPage((p) => p + 1)}>
                Suivants
              </Bouton>
            </div>
          )}
        </div>
      </Carte>
      <DetailLot etab={etab} id={ouvert} fermer={() => setOuvert(null)} />
    </>
  );
}

function DetailLot({ etab, id, fermer }: { etab: string; id: string | null; fermer: () => void }) {
  const q = useLot(etab, id);
  const l = q.data;
  return (
    <Dialogue
      ouvert={!!id}
      fermer={fermer}
      titre={l?.nomFichier ?? 'Lot'}
      description={l ? `${LIBELLE_TYPE[l.type ?? ''] ?? l.type} · reçu le ${dateHeure(l.recuLe)} · empreinte ${l.empreinteSha256?.slice(0, 12)}…` : undefined}
      pied={<Bouton onClick={fermer}>Fermer</Bouton>}
    >
      {q.isPending ? (
        <Chargement lignes={4} />
      ) : q.isError ? (
        <Erreur erreur={q.error} />
      ) : l ? (
        <div className={s.tiroir}>
          <div className={s.tiroirTitre}>
            <StatutLot statut={l.statut} />
            {l.termineLe && <span style={{ fontSize: 'var(--t-s)', color: 'var(--encre-3)' }}>terminé {depuis(l.termineLe)}</span>}
          </div>
          <div className={s.chiffresLot}>
            <div className={s.chiffreLot}>
              <span>Lignes</span>
              <strong>{nombre(l.nbLignes)}</strong>
            </div>
            <div className={s.chiffreLot}>
              <span>Rejets</span>
              <strong>{nombre(l.nbRejets)}</strong>
            </div>
            <div className={s.chiffreLot}>
              <span>Triplets</span>
              <strong>{nombre(l.nbTriplets)}</strong>
            </div>
          </div>
          {(l.rejets?.length ?? 0) > 0 && (
            <section>
              <h3 style={{ fontSize: 'var(--t-l)', marginBottom: 8 }}>Lignes rejetées</h3>
              <div className={s.rejets}>
                {l.rejets?.map((r, i) => (
                  <div key={i} className={s.rejet}>
                    <b>{r.ligne === 0 ? 'fichier' : `l. ${r.ligne}`}</b>
                    <span>{r.motif}</span>
                  </div>
                ))}
              </div>
            </section>
          )}
          <section>
            <h3 style={{ fontSize: 'var(--t-l)', marginBottom: 8 }}>Rapport de qualité</h3>
            {(l.rapportQualite?.length ?? 0) === 0 ? (
              <Message type="succes">Aucune violation des formes de qualité (SHACL).</Message>
            ) : (
              <div className={s.rejets}>
                {l.rapportQualite?.map((v, i) => (
                  <div key={i} className={s.rejet}>
                    <b>{v.severite?.replace(/.*#/, '')}</b>
                    <span>
                      {v.message}
                      <br />
                      <code style={{ color: 'var(--encre-3)' }}>{v.noeud?.replace(/.*\//, '')}</code>
                    </span>
                  </div>
                ))}
              </div>
            )}
          </section>
        </div>
      ) : null}
    </Dialogue>
  );
}
