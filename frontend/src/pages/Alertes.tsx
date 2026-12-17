import { useMemo } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import s from './Alertes.module.css';
import { useAlertes, useRegles } from '../api/hooks';
import type { FiltresAlertes } from '../api/hooks';
import { telecharger } from '../api/client';
import { useEtab } from '../lib/etablissement';
import {
  GRAVITES,
  LIBELLE_GRAVITE,
  LIBELLE_STATUT,
  LIBELLE_SUJET,
  STATUTS,
  dateHeure,
  nombre,
} from '../lib/format';
import type { Gravite, StatutAlerte } from '../lib/format';
import {
  BadgeGravite,
  BadgeStatut,
  Bouton,
  Carte,
  Chargement,
  Code,
  EnTetePage,
  Erreur,
  Vide,
  classesTableau,
  cx,
} from '../ui/primitives';

const TAILLE = 25;
const OUVERTES: StatutAlerte[] = STATUTS.filter((x) => x !== 'CLOTUREE');

function liste(p: URLSearchParams, cle: string): string[] {
  return p.getAll(cle).flatMap((v) => v.split(',')).filter(Boolean);
}

/** Filtres de l'URL → paramètres de l'API (l'URL reste partageable). */
export function filtresDepuisUrl(p: URLSearchParams): FiltresAlertes {
  const statuts = liste(p, 'statut');
  const f: FiltresAlertes = {
    page: Number(p.get('page') ?? 0) || 0,
    taille: TAILLE,
    tri: (p.get('tri') as FiltresAlertes['tri']) ?? 'gravite',
    regrouperParSujet: p.get('regrouper') === 'oui',
  };
  const code = liste(p, 'code');
  if (code.length) f.code = code;
  const volet = p.get('volet');
  if (volet === 'A' || volet === 'B') f.volet = volet;
  const gravite = liste(p, 'gravite').filter((g): g is Gravite => (GRAVITES as string[]).includes(g));
  if (gravite.length) f.gravite = gravite;
  const statut = statuts.includes('ouvertes')
    ? OUVERTES
    : statuts.filter((x): x is StatutAlerte => (STATUTS as string[]).includes(x));
  if (statut.length) f.statut = statut;
  const debut = p.get('depuis');
  if (debut) f.depuis = `${debut}T00:00:00Z`;
  const fin = p.get('jusqua');
  if (fin) f.jusqua = new Date(Date.parse(`${fin}T00:00:00Z`) + 86_400_000).toISOString();
  const personne = p.get('personne');
  if (personne) f.personne = personne;
  const service = p.get('service');
  if (service) f.service = service;
  return f;
}

export function Alertes() {
  const etab = useEtab();
  const [params, setParams] = useSearchParams();
  const navigate = useNavigate();
  const filtres = useMemo(() => filtresDepuisUrl(params), [params]);
  const q = useAlertes(etab, filtres);
  const regles = useRegles(etab);

  const modifier = (maj: (p: URLSearchParams) => void) => {
    const p = new URLSearchParams(params);
    maj(p);
    p.delete('page');
    setParams(p, { replace: true });
  };
  const basculer = (cle: string, valeur: string) =>
    modifier((p) => {
      const courant = liste(p, cle).filter((v) => v !== 'ouvertes');
      const suivant = courant.includes(valeur) ? courant.filter((v) => v !== valeur) : [...courant, valeur];
      p.delete(cle);
      suivant.forEach((v) => p.append(cle, v));
    });
  const fixer = (cle: string, valeur: string) =>
    modifier((p) => (valeur ? p.set(cle, valeur) : p.delete(cle)));

  const statutsActifs = new Set(filtres.statut ?? []);
  const gravitesActives = new Set(filtres.gravite ?? []);
  const codeActif = filtres.code?.[0] ?? '';
  const total = q.data?.total ?? 0;
  const page = filtres.page ?? 0;
  const pages = Math.max(1, Math.ceil(total / TAILLE));
  const filtresPresents = [...params.keys()].some((k) => k !== 'page' && k !== 'tri');

  const exporter = () => {
    const p = new URLSearchParams();
    Object.entries(filtres).forEach(([k, v]) => {
      if (k === 'page' || k === 'taille' || v === undefined) return;
      (Array.isArray(v) ? v : [v]).forEach((x) => p.append(k, String(x)));
    });
    void telecharger(`/etablissements/${etab}/alertes/export?${p.toString()}`, `alertes-${etab}.csv`);
  };

  return (
    <>
      <EnTetePage
        surtitre="Revue"
        titre={
          <>
            Les <em>alertes</em>
          </>
        }
        chapeau="Chaque ligne est un accès ou un compte qui mérite une explication. Ouvrez-la pour lire la preuve et conduire la revue."
        actions={
          <Bouton icone="telecharger" onClick={exporter} disabled={!q.data || total === 0}>
            Exporter en CSV
          </Bouton>
        }
      />

      <Carte corps={false} className={s.filtres}>
        <div className={s.rangee}>
          <fieldset className={s.groupe}>
            <legend>Gravité</legend>
            <div className={s.pilules}>
              {GRAVITES.map((g) => (
                <button key={g} type="button" className={s.pilule} aria-pressed={gravitesActives.has(g)} onClick={() => basculer('gravite', g)}>
                  {LIBELLE_GRAVITE[g]}
                </button>
              ))}
            </div>
          </fieldset>
          <fieldset className={s.groupe}>
            <legend>Volet</legend>
            <div className={s.pilules}>
              {(['A', 'B'] as const).map((v) => (
                <button key={v} type="button" className={s.pilule} aria-pressed={filtres.volet === v} onClick={() => fixer('volet', filtres.volet === v ? '' : v)}>
                  Volet {v}
                </button>
              ))}
            </div>
          </fieldset>
          <label className={s.groupe}>
            <span>Détection</span>
            <select className={s.petiteSaisie} value={codeActif} onChange={(e) => fixer('code', e.target.value)}>
              <option value="">Toutes</option>
              {(regles.data ?? []).map((r) => (
                <option key={r.code} value={r.code}>
                  {r.code} · {r.libelle}
                </option>
              ))}
            </select>
          </label>
        </div>
        <fieldset className={s.groupe}>
          <legend>Statut</legend>
          <div className={s.pilules}>
            <button
              type="button"
              className={s.pilule}
              aria-pressed={liste(params, 'statut').includes('ouvertes')}
              onClick={() => modifier((p) => {
                const actif = liste(p, 'statut').includes('ouvertes');
                p.delete('statut');
                if (!actif) p.set('statut', 'ouvertes');
              })}
            >
              Toutes les ouvertes
            </button>
            {STATUTS.map((x) => (
              <button
                key={x}
                type="button"
                className={s.pilule}
                aria-pressed={statutsActifs.has(x) && !liste(params, 'statut').includes('ouvertes')}
                onClick={() => basculer('statut', x)}
              >
                {LIBELLE_STATUT[x]}
              </button>
            ))}
          </div>
        </fieldset>
        <div className={s.rangee}>
          <label className={s.groupe}>
            <span>Personne (identifiant)</span>
            <input className={s.petiteSaisie} defaultValue={params.get('personne') ?? ''} placeholder="P-INF-01" onBlur={(e) => fixer('personne', e.target.value.trim())} onKeyDown={(e) => e.key === 'Enter' && fixer('personne', e.currentTarget.value.trim())} />
          </label>
          <label className={s.groupe}>
            <span>Service</span>
            <input className={s.petiteSaisie} defaultValue={params.get('service') ?? ''} placeholder="Urgences" onBlur={(e) => fixer('service', e.target.value.trim())} onKeyDown={(e) => e.key === 'Enter' && fixer('service', e.currentTarget.value.trim())} />
          </label>
          <label className={s.groupe}>
            <span>Du</span>
            <input type="date" className={s.petiteSaisie} value={params.get('depuis') ?? ''} onChange={(e) => fixer('depuis', e.target.value)} />
          </label>
          <label className={s.groupe}>
            <span>Au</span>
            <input type="date" className={s.petiteSaisie} value={params.get('jusqua') ?? ''} onChange={(e) => fixer('jusqua', e.target.value)} />
          </label>
          <label className={s.groupe}>
            <span>Trier par</span>
            <select className={s.petiteSaisie} value={filtres.tri} onChange={(e) => fixer('tri', e.target.value)}>
              <option value="gravite">Gravité</option>
              <option value="horodatage">Date de l’événement</option>
              <option value="statut">Statut</option>
            </select>
          </label>
          <label className={s.bascule}>
            <input type="checkbox" checked={filtres.regrouperParSujet ?? false} onChange={(e) => fixer('regrouper', e.target.checked ? 'oui' : '')} />
            Regrouper par sujet
          </label>
          {filtresPresents && (
            <Bouton variante="discret" petit icone="croix" onClick={() => setParams(new URLSearchParams(), { replace: true })}>
              Effacer les filtres
            </Bouton>
          )}
        </div>
      </Carte>

      <Carte corps={false}>
        <div className={s.resume} aria-live="polite">
          <span>
            <strong className="chiffres">{q.data ? nombre(total) : '…'}</strong> alerte{total > 1 ? 's' : ''}
            {filtres.regrouperParSujet ? ' (une ligne par sujet)' : ''}
          </span>
          {q.isFetching && !q.isPending && <span>Mise à jour…</span>}
        </div>
        {q.isPending ? (
          <div style={{ padding: 24 }}>
            <Chargement lignes={6} libelle="Chargement des alertes…" />
          </div>
        ) : q.isError ? (
          <Erreur erreur={q.error} reessayer={() => void q.refetch()} />
        ) : total === 0 ? (
          <Vide titre={filtresPresents ? 'Aucune alerte ne correspond' : 'Rien à signaler'}>
            {filtresPresents
              ? 'Élargissez la période ou retirez un filtre.'
              : 'Aucune alerte dans votre périmètre. Les détections tournent à chaque exécution.'}
          </Vide>
        ) : (
          <>
            <div className={cx(classesTableau.conteneur, q.isPlaceholderData && s.chargementDiscret)}>
              <table className={classesTableau.tableau}>
                <caption className="visuellement-cache">Alertes de l’établissement</caption>
                <thead>
                  <tr>
                    <th scope="col">Gravité</th>
                    <th scope="col">Alerte</th>
                    <th scope="col">Personne</th>
                    <th scope="col">Événement</th>
                    <th scope="col">Statut</th>
                  </tr>
                </thead>
                <tbody>
                  {q.data.contenu?.map((a) => (
                    <tr
                      key={a.id}
                      className={cx(s.ligne, a.gravite && s[`r-${a.gravite}`])}
                      onClick={(e) => {
                        if ((e.target as HTMLElement).closest('a')) return;
                        navigate(`/alertes/${a.id}`);
                      }}
                    >
                      <td>{a.gravite && <BadgeGravite gravite={a.gravite} />}</td>
                      <td>
                        <span style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                          <Code code={a.code ?? ''} />
                          <Link to={`/alertes/${a.id}`} className={s.libelle}>
                            {a.libelle}
                          </Link>
                        </span>
                        <span className={s.details}>{a.details}</span>
                        {(a.autresCodesMemeSujet?.length ?? 0) > 0 && (
                          <span className={s.cumul}>
                            Même {(LIBELLE_SUJET[a.sujetType ?? ''] ?? 'sujet').toLowerCase()} :
                            {a.autresCodesMemeSujet?.map((c) => <Code key={c} code={c} />)}
                          </span>
                        )}
                      </td>
                      <td>
                        {a.personneNom ? (
                          <>
                            <span className={s.personne}>{a.personneNom}</span>
                            <br />
                            <span className={s.service}>{a.personneService ?? '—'}</span>
                          </>
                        ) : (
                          <span className={s.service}>
                            {LIBELLE_SUJET[a.sujetType ?? ''] ?? 'Sujet'} <span className="mono">{a.sujetIdSource}</span>
                          </span>
                        )}
                      </td>
                      <td className="chiffres" style={{ whiteSpace: 'nowrap' }}>
                        {dateHeure(a.horodatageEvenement)}
                      </td>
                      <td>{a.statut && <BadgeStatut statut={a.statut} />}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {pages > 1 && (
              <nav className={s.pagination} aria-label="Pagination">
                <Bouton petit icone="retour" disabled={page === 0} onClick={() => setParams((p) => { p.set('page', String(page - 1)); return p; })}>
                  Précédente
                </Bouton>
                <span>
                  Page {page + 1} sur {pages}
                </span>
                <Bouton petit disabled={page + 1 >= pages} onClick={() => setParams((p) => { p.set('page', String(page + 1)); return p; })}>
                  Suivante
                </Bouton>
              </nav>
            )}
          </>
        )}
      </Carte>
    </>
  );
}
