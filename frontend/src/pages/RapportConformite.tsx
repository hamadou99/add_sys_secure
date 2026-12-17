import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import s from './RapportConformite.module.css';
import { enregistrer, rapportConformite } from '../api/client';
import { useEtab } from '../lib/etablissement';
import { Bouton, EnTetePage, Erreur, Champ, classeSaisie, cx } from '../ui/primitives';
import { Icone } from '../ui/Icone';

/** Date locale AAAA-MM-JJ (Africa/Dakar = UTC, docs : CLAUDE.md §5). */
function iso(d: Date) {
  return d.toISOString().slice(0, 10);
}

type Preset = { cle: string; libelle: string; periode: (aujourdhui: Date) => [string, string] };

const PRESETS: Preset[] = [
  {
    cle: 'mois-precedent',
    libelle: 'Mois précédent',
    periode: (t) => [
      iso(new Date(Date.UTC(t.getUTCFullYear(), t.getUTCMonth() - 1, 1))),
      iso(new Date(Date.UTC(t.getUTCFullYear(), t.getUTCMonth(), 0))),
    ],
  },
  {
    cle: 'mois-en-cours',
    libelle: 'Mois en cours',
    periode: (t) => [iso(new Date(Date.UTC(t.getUTCFullYear(), t.getUTCMonth(), 1))), iso(t)],
  },
  {
    cle: 'trimestre-precedent',
    libelle: 'Trimestre précédent',
    periode: (t) => {
      const q = Math.floor(t.getUTCMonth() / 3);
      return [
        iso(new Date(Date.UTC(t.getUTCFullYear(), (q - 1) * 3, 1))),
        iso(new Date(Date.UTC(t.getUTCFullYear(), q * 3, 0))),
      ];
    },
  },
  {
    cle: 'annee',
    libelle: '12 derniers mois',
    periode: (t) => [
      iso(new Date(Date.UTC(t.getUTCFullYear() - 1, t.getUTCMonth(), t.getUTCDate() + 1))),
      iso(t),
    ],
  },
];

const SECTIONS = [
  ['Synthèse', 'alertes nouvelles, clôturées, ouvertes ; répartition par gravité'],
  ['Données reçues', 'lots par type, lignes lues et rejetées, exécutions'],
  ['Alertes par détection', 'nouvelles, qualifications à la clôture, restant ouvertes'],
  ['Délais', 'traitement (médiane, 90e centile) et réponses aux demandes de justification'],
  ['Incidents confirmés', 'avec le commentaire de clôture, sans nom ni pseudonyme'],
  ['Traçabilité', 'actions journalisées et intégrité de la chaîne du journal'],
  ['Méthode et visa', 'bornes, minimisation, cadre pour la signature du DPO'],
] as const;

export function RapportConformite() {
  const etab = useEtab();
  const [aujourdhui] = useState(() => new Date());
  const [preset, setPreset] = useState('mois-precedent');
  const [debut, setDebut] = useState(() => PRESETS[0]!.periode(aujourdhui)[0]);
  const [fin, setFin] = useState(() => PRESETS[0]!.periode(aujourdhui)[1]);
  const cadre = useRef<HTMLIFrameElement>(null);
  const [hauteur, setHauteur] = useState(900);

  const generation = useMutation({
    mutationFn: () => rapportConformite(etab, debut, fin),
  });
  const rapport = generation.data;

  // Un nouvel établissement efface le rapport affiché.
  const { reset } = generation;
  useEffect(() => reset(), [etab, reset]);

  function choisir(p: Preset) {
    const [d, f] = p.periode(aujourdhui);
    setPreset(p.cle);
    setDebut(d);
    setFin(f);
  }

  function etablir(e: FormEvent) {
    e.preventDefault();
    generation.mutate();
  }

  function ajuster() {
    const doc = cadre.current?.contentDocument;
    if (doc?.documentElement) setHauteur(doc.documentElement.scrollHeight + 4);
  }

  return (
    <>
      <EnTetePage
        surtitre="Rendre compte"
        titre="Rapport de conformité"
        chapeau="Un document daté, imprimable et archivable : ce que Sentinelle a contrôlé sur une période, ce que l’équipe de revue en a fait, et la preuve que l’outil lui-même n’a pas été altéré."
      />

      <form className={s.periode} onSubmit={etablir} aria-label="Période du rapport">
        <div className={s.presets} role="group" aria-label="Périodes usuelles">
          {PRESETS.map((p) => (
            <button
              key={p.cle}
              type="button"
              className={cx(s.preset, preset === p.cle && s.presetActif)}
              aria-pressed={preset === p.cle}
              onClick={() => choisir(p)}
            >
              {p.libelle}
            </button>
          ))}
        </div>
        <div className={s.dates}>
          <Champ etiquette="Du">
            {(id) => (
              <input
                id={id}
                type="date"
                className={classeSaisie}
                value={debut}
                max={iso(aujourdhui)}
                required
                onChange={(e) => {
                  setDebut(e.target.value);
                  setPreset('');
                }}
              />
            )}
          </Champ>
          <span className={s.fleche} aria-hidden="true">
            <Icone nom="fleche" taille={16} />
          </span>
          <Champ etiquette="Au (inclus)">
            {(id) => (
              <input
                id={id}
                type="date"
                className={classeSaisie}
                value={fin}
                min={debut}
                required
                onChange={(e) => {
                  setFin(e.target.value);
                  setPreset('');
                }}
              />
            )}
          </Champ>
          <Bouton type="submit" variante="principal" icone="rapport" occupe={generation.isPending}>
            {rapport ? 'Établir à nouveau' : 'Établir le rapport'}
          </Bouton>
        </div>
      </form>

      {generation.isError && <Erreur erreur={generation.error} reessayer={() => generation.mutate()} />}

      {rapport ? (
        <section className={s.apercu} aria-label="Aperçu du rapport">
          <div className={s.outils}>
            <p className={s.fichier}>
              <Icone nom="rapport" taille={16} />
              <span>{rapport.nomFichier}</span>
            </p>
            <div className={s.boutons}>
              <Bouton
                icone="telecharger"
                onClick={() => enregistrer(rapport.html, 'text/html;charset=utf-8', rapport.nomFichier)}
              >
                Enregistrer (.html)
              </Bouton>
              <Bouton variante="accent" icone="imprimer" onClick={() => cadre.current?.contentWindow?.print()}>
                Imprimer ou PDF
              </Bouton>
            </div>
          </div>
          <div className={s.bureau}>
            <iframe
              ref={cadre}
              title="Rapport de conformité"
              className={s.cadre}
              // Aucun script : le document n'en contient pas et ne peut pas en exécuter.
              sandbox="allow-same-origin allow-modals"
              srcDoc={rapport.html}
              onLoad={ajuster}
              style={{ height: hauteur }}
            />
          </div>
        </section>
      ) : (
        !generation.isPending && (
          <section className={s.sommaire} aria-label="Contenu du rapport">
            <div className={s.sommaireTete}>
              <span className={s.sceau} aria-hidden="true">
                <Icone nom="bouclier" taille={22} />
              </span>
              <div>
                <h2>Ce que contient le rapport</h2>
                <p>Limité à votre périmètre d’alertes. Chaque rapport établi est inscrit au journal d’audit.</p>
              </div>
            </div>
            <ol className={s.sections}>
              {SECTIONS.map(([titre, detail], i) => (
                <li key={titre}>
                  <span className={s.num}>{String(i + 1).padStart(2, '0')}</span>
                  <span>
                    <strong>{titre}</strong>
                    <span className={s.detail}>{detail}</span>
                  </span>
                </li>
              ))}
            </ol>
          </section>
        )
      )}
    </>
  );
}
