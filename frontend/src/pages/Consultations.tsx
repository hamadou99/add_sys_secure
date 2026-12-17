import { useState } from 'react';
import type { FormEvent } from 'react';
import s from './Consultations.module.css';
import { useConsultation, useEquipeSoin, usePisteAudit } from '../api/hooks';
import type { Schemas } from '../api/client';
import { useEtab } from '../lib/etablissement';
import { useIdentite } from '../auth/Auth';
import { peut } from '../lib/roles';
import type { Droit } from '../lib/roles';
import { dateHeure, nombre } from '../lib/format';
import { Bouton, Carte, Chargement, EnTetePage, Erreur, Onglets, Vide, classeSaisie, classesTableau } from '../ui/primitives';
import { Icone } from '../ui/Icone';

type Onglet = 'equipe' | 'piste' | 'politiques' | 'refus' | 'statistiques';

const ONGLETS: { valeur: Onglet; libelle: string; droit: Droit }[] = [
  { valeur: 'equipe', libelle: 'Équipe de soin', droit: 'equipeSoin' },
  { valeur: 'piste', libelle: 'Piste d’audit d’un dossier', droit: 'pisteAudit' },
  { valeur: 'politiques', libelle: 'Politiques', droit: 'politiques' },
  { valeur: 'statistiques', libelle: 'Statistiques', droit: 'statistiques' },
  { valeur: 'refus', libelle: 'Accès refusés', droit: 'accesRefuses' },
];

const COLONNES: Record<string, string> = {
  professionnel: 'Identifiant',
  nom: 'Nom',
  role: 'Rôle',
  depuis: 'Depuis',
  date: 'Date',
  demandeur: 'Demandeur',
  element: 'Élément consulté',
  action: 'Action',
  contexte: 'Contexte',
  decision: 'Décision',
  demande: 'Demande',
  ressource: 'Ressource',
  politique: 'Politique appliquée',
  motif: 'Motif',
  service: 'Service',
  categorie: 'Catégorie',
  acces: 'Accès',
  refus: 'Refus',
};

const DATE = /^\d{4}-\d{2}-\d{2}T/;
function cellule(v: string | null | undefined) {
  if (v == null || v === '') return '—';
  return DATE.test(v) ? dateHeure(v) : v;
}

export function Consultations() {
  const { roles } = useIdentite();
  const visibles = ONGLETS.filter((o) => peut(roles, o.droit));
  const [onglet, setOnglet] = useState<Onglet>(visibles[0]?.valeur ?? 'politiques');

  return (
    <>
      <EnTetePage
        surtitre="Explorer"
        titre={
          <>
            Les <em>consultations</em>
          </>
        }
        chapeau="Des questions directes posées au graphe des accès : qui soigne ce patient, qui a ouvert ce dossier, que permet chaque rôle. Chaque consultation est journalisée."
      />
      <div className={s.barreOutils}>
        <Onglets libelle="Consultations" valeur={onglet} changer={setOnglet} options={visibles.map((o) => ({ valeur: o.valeur, libelle: o.libelle }))} />
      </div>
      <div role="tabpanel">
        {onglet === 'equipe' && <EquipeSoin />}
        {onglet === 'piste' && <PisteAudit />}
        {onglet === 'politiques' && <Politiques />}
        {onglet === 'statistiques' && <Statistiques />}
        {onglet === 'refus' && <Refus />}
      </div>
    </>
  );
}

function TableauResultat({ tableau, legende }: { tableau: Schemas['Tableau']; legende: string }) {
  const colonnes = tableau.colonnes ?? [];
  return (
    <div className={classesTableau.conteneur}>
      <table className={classesTableau.tableau}>
        <caption className="visuellement-cache">{legende}</caption>
        <thead>
          <tr>
            {colonnes.map((c) => (
              <th key={c} scope="col">
                {COLONNES[c] ?? c}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {tableau.lignes?.map((l, i) => (
            <tr key={i}>
              {l.map((v, j) => (
                <td key={j} className={colonnes[j] === 'date' ? 'chiffres' : undefined}>
                  {cellule(v)}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function Recherche({
  etiquette,
  exemple,
  motif,
  valider,
}: {
  etiquette: string;
  exemple: string;
  motif?: RegExp;
  valider: (v: string) => void;
}) {
  const [valeur, setValeur] = useState('');
  const correct = !motif || motif.test(valeur.trim());
  const soumettre = (e: FormEvent) => {
    e.preventDefault();
    if (valeur.trim() && correct) valider(valeur.trim());
  };
  return (
    <form className={s.recherche} onSubmit={soumettre} role="search">
      <label style={{ display: 'grid', gap: 6 }}>
        <span style={{ fontWeight: 600, fontSize: 'var(--t-s)' }}>{etiquette}</span>
        <input className={classeSaisie} value={valeur} placeholder={exemple} onChange={(e) => setValeur(e.target.value)} aria-invalid={!correct || undefined} />
      </label>
      <Bouton type="submit" variante="principal" icone="loupe" disabled={!valeur.trim() || !correct}>
        Consulter
      </Bouton>
    </form>
  );
}

function initiales(nom: string) {
  const p = nom.split(/\s+/);
  return ((p[0]?.[0] ?? '') + (p[1]?.[0] ?? '')).toUpperCase();
}

function EquipeSoin() {
  const etab = useEtab();
  const [patient, setPatient] = useState('');
  const q = useEquipeSoin(etab, patient);
  return (
    <Carte>
      <p className={s.intro}>
        Les professionnels qui ont une relation de soin <strong>active</strong> avec le patient. Le patient
        est désigné par son pseudonyme, jamais par son nom.
      </p>
      <Recherche etiquette="Pseudonyme du patient" exemple="HX-0001" motif={/^HX-[A-Za-z0-9-]+$/} valider={setPatient} />
      {!patient ? null : q.isPending ? (
        <Chargement lignes={3} />
      ) : q.isError ? (
        <Erreur erreur={q.error} />
      ) : (q.data.lignes?.length ?? 0) === 0 ? (
        <Vide titre="Aucune relation de soin active">
          Aucun professionnel n’a de relation de soin active avec <span className="mono">{patient}</span>.
        </Vide>
      ) : (
        <div className={s.equipe}>
          {q.data.lignes?.map(([id, nom, role, debut], i) => (
            <div key={i} className={s.membre}>
              <span className={s.initiales} aria-hidden="true">
                {initiales(nom ?? '')}
              </span>
              <span>
                <strong>{nom}</strong>
                <span>
                  {role} · depuis {cellule(debut)}
                </span>
                <br />
                <span className="mono">{id}</span>
              </span>
            </div>
          ))}
        </div>
      )}
    </Carte>
  );
}

function PisteAudit() {
  const etab = useEtab();
  const [dossier, setDossier] = useState('');
  const q = usePisteAudit(etab, dossier);
  return (
    <Carte>
      <p className={s.intro}>
        Tous les accès à un dossier : qui, quand, quelle action, dans quel contexte et avec quelle
        décision.
      </p>
      <Recherche etiquette="Identifiant du dossier" exemple="DOS-0003" valider={setDossier} />
      {!dossier ? null : q.isPending ? (
        <Chargement lignes={4} />
      ) : q.isError ? (
        <Erreur erreur={q.error} />
      ) : (q.data.lignes?.length ?? 0) === 0 ? (
        <Vide titre="Aucun accès">Aucun accès enregistré pour <span className="mono">{dossier}</span>.</Vide>
      ) : (
        <TableauResultat tableau={q.data} legende={`Piste d’audit du dossier ${dossier}`} />
      )}
    </Carte>
  );
}

function Politiques() {
  const etab = useEtab();
  const q = useConsultation(etab, 'politiques');
  if (q.isPending) return <Carte><Chargement lignes={5} /></Carte>;
  if (q.isError) return <Carte><Erreur erreur={q.error} reessayer={() => void q.refetch()} /></Carte>;
  const lignes = (q.data.lignes ?? []).map(([role, cats]) => ({
    role: role ?? '',
    categories: new Set((cats ?? '').split(',').map((c) => c.trim()).filter(Boolean)),
  }));
  const categories = [...new Set(lignes.flatMap((l) => [...l.categories]))].sort((a, b) => a.localeCompare(b, 'fr'));
  if (lignes.length === 0)
    return <Carte><Vide titre="Aucune politique">Déposez le fichier des politiques d’accès.</Vide></Carte>;
  return (
    <Carte titre="Catégories lisibles par rôle">
      <p className={s.intro}>
        Une coche indique une permission de lecture qui n’est contredite par aucune interdiction.
      </p>
      <div className={classesTableau.conteneur}>
        <table className={`${classesTableau.tableau} ${s.matrice}`}>
          <caption className="visuellement-cache">Matrice rôle par catégorie de données</caption>
          <thead>
            <tr>
              <th scope="col" style={{ writingMode: 'horizontal-tb', transform: 'none', height: 'auto' }}>Rôle</th>
              {categories.map((c) => (
                <th key={c} scope="col">
                  {c}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {lignes.map((l) => (
              <tr key={l.role}>
                <th scope="row">{l.role}</th>
                {categories.map((c) => (
                  <td key={c} className={s.cellule}>
                    {l.categories.has(c) ? (
                      <span className={s.oui} title={`${l.role} : lecture de ${c}`}>
                        <Icone nom="check" taille={15} />
                        <span className="visuellement-cache">Lecture permise</span>
                      </span>
                    ) : (
                      <span className={s.non}>
                        <span aria-hidden="true">·</span>
                        <span className="visuellement-cache">Non</span>
                      </span>
                    )}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </Carte>
  );
}

function Statistiques() {
  const etab = useEtab();
  const q = useConsultation(etab, 'statistiques');
  if (q.isPending) return <Carte><Chargement lignes={5} /></Carte>;
  if (q.isError) return <Carte><Erreur erreur={q.error} reessayer={() => void q.refetch()} /></Carte>;
  const lignes = (q.data.lignes ?? []).map(([service, categorie, acces, refus]) => ({
    service: service ?? '',
    categorie: categorie ?? '',
    acces: Number(acces ?? 0),
    refus: Number(refus ?? 0),
  }));
  const max = Math.max(1, ...lignes.map((l) => l.acces));
  if (lignes.length === 0) return <Carte><Vide titre="Aucun accès">Déposez un journal des accès.</Vide></Carte>;
  return (
    <Carte titre="Accès par service et catégorie">
      <div className={s.legende}>
        <span className={s.cle}><span className={s.carre} style={{ background: 'var(--serie-1)' }} /> Accordés</span>
        <span className={s.cle}><span className={s.carre} style={{ background: 'var(--g-critique)' }} /> Refusés</span>
      </div>
      <div className={s.barres}>
        {lignes.map((l, i) => (
          <div key={i} className={s.barreLigne}>
            <strong>{l.service}</strong>
            <span>{l.categorie}</span>
            <span className={s.piste} role="img" aria-label={`${l.acces} accès dont ${l.refus} refusés`}>
              <span className={s.accorde} style={{ width: `${((l.acces - l.refus) / max) * 100}%` }} />
              {l.refus > 0 && <span className={s.refuse} style={{ width: `${(l.refus / max) * 100}%` }} />}
            </span>
            <span className="chiffres" style={{ textAlign: 'right' }}>
              {nombre(l.acces)}
              {l.refus > 0 && <span style={{ color: 'var(--g-critique)' }}> · {l.refus} ref.</span>}
            </span>
          </div>
        ))}
      </div>
      <details style={{ marginTop: 20 }}>
        <summary style={{ cursor: 'pointer', color: 'var(--primaire)', fontWeight: 600, fontSize: 'var(--t-s)' }}>Voir en tableau</summary>
        <div style={{ marginTop: 12 }}>
          <TableauResultat tableau={q.data} legende="Accès par service et catégorie" />
        </div>
      </details>
    </Carte>
  );
}

function Refus() {
  const etab = useEtab();
  const q = useConsultation(etab, 'acces-refuses');
  if (q.isPending) return <Carte><Chargement lignes={5} /></Carte>;
  if (q.isError) return <Carte><Erreur erreur={q.error} reessayer={() => void q.refetch()} /></Carte>;
  if ((q.data.lignes?.length ?? 0) === 0)
    return <Carte><Vide titre="Aucun accès refusé">Le système source n’a refusé aucun accès sur la période chargée.</Vide></Carte>;
  return (
    <Carte titre="Accès refusés et politique appliquée" corps={false}>
      <div style={{ paddingTop: 12 }}>
        <TableauResultat tableau={q.data} legende="Accès refusés" />
      </div>
    </Carte>
  );
}
