import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import s from './AlerteDetail.module.css';
import { useAlerte, useTransition } from '../api/hooks';
import type { Schemas } from '../api/client';
import { ProblemeApi } from '../api/client';
import {
  DESCRIPTION_QUALIFICATION,
  LIBELLE_ACTION,
  LIBELLE_EVENEMENT,
  LIBELLE_QUALIFICATION,
  LIBELLE_STATUT,
  LIBELLE_SUJET,
  dateHeure,
  depuis,
} from '../lib/format';
import type { Action, Qualification, StatutAlerte } from '../lib/format';
import {
  BadgeGravite,
  BadgeStatut,
  Bouton,
  Carte,
  Champ,
  Chargement,
  Code,
  Dialogue,
  Erreur,
  Message,
  classeSaisie,
  cx,
} from '../ui/primitives';
import { Icone } from '../ui/Icone';
import type { NomIcone } from '../ui/Icone';

type Variable = { type?: string; valeur?: string; libelle?: string; typeDonnee?: string };

const ORDRE_ACTIONS: Action[] = [
  'PRENDRE_EN_CHARGE',
  'DEMANDER_JUSTIFICATION',
  'RELANCER',
  'CLORE',
  'ROUVRIR',
  'ASSIGNER',
  'COMMENTER',
];

const ICONE_ACTION: Record<Action, NomIcone> = {
  PRENDRE_EN_CHARGE: 'utilisateur',
  DEMANDER_JUSTIFICATION: 'message',
  RELANCER: 'rafraichir',
  CLORE: 'check',
  ROUVRIR: 'retour',
  COMMENTER: 'message',
  ASSIGNER: 'equipe',
};

const ICONE_EVENEMENT: Record<string, NomIcone> = {
  CREATION: 'alerte',
  REDETECTION: 'rafraichir',
  ASSIGNATION: 'equipe',
  PRISE_EN_CHARGE: 'utilisateur',
  DEMANDE_JUSTIFICATION: 'message',
  RELANCE: 'rafraichir',
  JUSTIFICATION: 'message',
  CLOTURE: 'check',
  REOUVERTURE: 'retour',
  COMMENTAIRE: 'message',
};

/** Identifiant lisible d'une IRI de fait : dernier segment décodé. */
function segment(iri?: string) {
  if (!iri) return '';
  try {
    return decodeURIComponent(iri.slice(Math.max(iri.lastIndexOf('/'), iri.lastIndexOf('#')) + 1));
  } catch {
    return iri;
  }
}

/** Dossier ou patient pseudonymisé : variable de la requête, sinon cité dans l'explication. */
function dossierDe(variables: Record<string, Variable>, details?: string): string | null {
  for (const cle of ['dossier', 'patient']) {
    const v = variables[cle];
    if (v?.valeur) return v.libelle && /^HX-|^DOS-/.test(v.libelle) ? v.libelle : segment(v.valeur);
  }
  return details?.match(/\b(?:DOS|HX)-[A-Za-z0-9-]+\b/)?.[0] ?? null;
}

export function AlerteDetail() {
  const { id = '' } = useParams();
  const q = useAlerte(id);

  if (q.isPending)
    return (
      <Carte>
        <Chargement lignes={6} libelle="Chargement de l’alerte…" />
      </Carte>
    );
  if (q.isError)
    return (
      <>
        <Link to="/alertes" className={s.retour}>
          <Icone nom="retour" taille={16} /> Alertes
        </Link>
        <Carte>
          <Erreur erreur={q.error} reessayer={() => void q.refetch()} />
        </Carte>
      </>
    );
  return <Fiche alerte={q.data} />;
}

function Fiche({ alerte: a }: { alerte: Schemas['AlerteDetail'] }) {
  const [action, setAction] = useState<Action | null>(null);
  const preuve = (a.preuve ?? {}) as {
    variables?: Record<string, Variable>;
    fichier?: string;
    versionRequete?: string;
    parametres?: Record<string, unknown>;
  };
  const variables = preuve.variables ?? {};
  const dossier = dossierDe(variables, a.details);
  const actions = ORDRE_ACTIONS.filter((x) => a.actionsPossibles?.includes(x));
  const evenements = [...(a.evenements ?? [])].reverse();

  return (
    <>
      <Link to="/alertes" className={s.retour}>
        <Icone nom="retour" taille={16} /> Alertes
      </Link>
      <header className={s.entete}>
        <div className={s.etiquettes}>
          <Code code={a.code ?? ''} />
          {a.gravite && <BadgeGravite gravite={a.gravite} />}
          {a.statut && <BadgeStatut statut={a.statut} />}
          {a.qualification && (
            <span style={{ fontSize: 'var(--t-s)', color: 'var(--encre-2)' }}>
              · {LIBELLE_QUALIFICATION[a.qualification]}
            </span>
          )}
        </div>
        <h1 className={s.titre}>{a.libelle}</h1>
        <section className={s.explication} aria-labelledby="titre-explication">
          <p id="titre-explication" className={s.explicationTitre}>
            Pourquoi cette alerte
          </p>
          <p className={s.explicationTexte}>{a.details}</p>
        </section>
        <div className={s.actions}>
          {actions.length === 0 ? (
            <span className={s.lectureSeule}>
              <Icone nom="cadenas" taille={16} /> Lecture seule : aucune action ne vous est ouverte sur
              cette alerte dans son état actuel.
            </span>
          ) : (
            actions.map((x, i) => (
              <Bouton
                key={x}
                variante={i === 0 && x !== 'COMMENTER' && x !== 'ASSIGNER' ? 'principal' : 'secondaire'}
                icone={ICONE_ACTION[x]}
                onClick={() => setAction(x)}
              >
                {LIBELLE_ACTION[x]}
              </Bouton>
            ))
          )}
        </div>
      </header>

      <div className={s.grille}>
        <div className={s.colonne}>
          <Carte titre="Les faits">
            <dl className={s.faits}>
              <div className={s.fait}>
                <dt>Personne</dt>
                <dd>
                  {a.personneNom ?? '—'}
                  {a.personneNom && <span className={s.faitSous}>{segment(variables.personne?.valeur) || ' '}</span>}
                </dd>
              </div>
              <div className={s.fait}>
                <dt>Service</dt>
                <dd>{a.personneService ?? '—'}</dd>
              </div>
              <div className={s.fait}>
                <dt>Horodatage de l’événement</dt>
                <dd className="chiffres">{dateHeure(a.horodatageEvenement)}</dd>
              </div>
              <div className={s.fait}>
                <dt>Dossier pseudonymisé</dt>
                <dd className="mono">{dossier ?? '—'}</dd>
              </div>
              <div className={s.fait}>
                <dt>Sujet</dt>
                <dd>
                  {LIBELLE_SUJET[a.sujetType ?? ''] ?? a.sujetType} <span className="mono">{a.sujetIdSource}</span>
                </dd>
              </div>
              <div className={s.fait}>
                <dt>Assignée à</dt>
                <dd>{a.assigneeA ?? 'Personne'}</dd>
              </div>
              <div className={s.fait}>
                <dt>Première détection</dt>
                <dd className="chiffres">{dateHeure(a.premiereDetectionLe)}</dd>
              </div>
              <div className={s.fait}>
                <dt>Dernière détection</dt>
                <dd className="chiffres">{dateHeure(a.derniereDetectionLe)}</dd>
              </div>
            </dl>
            {(a.autresCodesMemeSujet?.length ?? 0) > 0 && (
              <p style={{ marginTop: 20, display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap', fontSize: 'var(--t-s)', color: 'var(--encre-2)' }}>
                Ce sujet déclenche aussi :
                {a.autresCodesMemeSujet?.map((c) => (
                  <Link key={c} to={`/alertes?code=${c}`} aria-label={`Alertes ${c}`}>
                    <Code code={c} />
                  </Link>
                ))}
              </p>
            )}
          </Carte>

          <Carte corps={false}>
            <details className={s.preuve}>
              <summary>
                <span style={{ display: 'inline-flex', gap: 10, alignItems: 'center' }}>
                  <Icone nom="bouclier" /> Preuve technique
                  <span style={{ fontWeight: 400, color: 'var(--encre-3)', fontSize: 'var(--t-s)' }}>
                    {Object.keys(variables).length} variables liées par la requête
                  </span>
                </span>
                <Icone nom="chevronBas" />
              </summary>
              <div className={s.preuveCorps}>
                <table className={s.variables}>
                  <caption className="visuellement-cache">Variables de la détection</caption>
                  <tbody>
                    {Object.entries(variables).map(([nom, v]) => (
                      <tr key={nom}>
                        <th scope="row">?{nom}</th>
                        <td>
                          {v.type === 'iri' ? (
                            <>
                              {v.libelle ?? segment(v.valeur)}
                              <span className={s.iri}>{v.valeur}</span>
                            </>
                          ) : (
                            <span className="mono">{v.valeur}</span>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
                <dl className={s.meta}>
                  <dt>Requête</dt>
                  <dd className="mono">{preuve.fichier ?? '—'}</dd>
                  <dt>Empreinte</dt>
                  <dd className="mono">{preuve.versionRequete?.slice(0, 16) ?? '—'}…</dd>
                  <dt>Paramètres</dt>
                  <dd className="mono">{JSON.stringify(preuve.parametres ?? {})}</dd>
                </dl>
              </div>
            </details>
          </Carte>
        </div>

        <Carte titre="Historique">
          <ol className={s.chronologie}>
            {evenements.map((e, i) => (
              <li key={i} className={s.evenement}>
                <span className={cx(s.puce, i === 0 && s.puceForte)} aria-hidden="true">
                  <Icone nom={ICONE_EVENEMENT[e.type ?? ''] ?? 'info'} taille={13} />
                </span>
                <p className={s.evenementTitre}>{LIBELLE_EVENEMENT[e.type ?? ''] ?? e.type}</p>
                <p className={s.evenementMeta}>
                  {e.acteur} · {dateHeure(e.horodatage)} · {depuis(e.horodatage)}
                  {e.statutAvant && e.statutApres && e.statutAvant !== e.statutApres && (
                    <>
                      {' '}
                      · {LIBELLE_STATUT[e.statutAvant as StatutAlerte] ?? e.statutAvant} →{' '}
                      {LIBELLE_STATUT[e.statutApres as StatutAlerte] ?? e.statutApres}
                    </>
                  )}
                </p>
                {e.contenu && <p className={s.citation}>{e.contenu}</p>}
              </li>
            ))}
          </ol>
        </Carte>
      </div>

      {action && <DialogueAction alerte={a} action={action} fermer={() => setAction(null)} />}
    </>
  );
}

const TEXTES: Record<Action, { description: string; etiquette: string; obligatoire: boolean; bouton: string }> = {
  PRENDRE_EN_CHARGE: {
    description: 'L’alerte passe en analyse et vous est attribuée.',
    etiquette: 'Note (facultative)',
    obligatoire: false,
    bouton: 'Prendre en charge',
  },
  DEMANDER_JUSTIFICATION: {
    description:
      'La personne concernée verra votre message dans « Mes alertes », sans la preuve technique. Restez factuel et bienveillant.',
    etiquette: 'Message à la personne',
    obligatoire: false,
    bouton: 'Envoyer la demande',
  },
  RELANCER: {
    description: 'La demande reste ouverte ; la relance est inscrite à l’historique.',
    etiquette: 'Message de relance',
    obligatoire: false,
    bouton: 'Relancer',
  },
  CLORE: {
    description: 'Qualifiez l’alerte. La clôture est définitive sauf réouverture motivée.',
    etiquette: 'Commentaire',
    obligatoire: false,
    bouton: 'Clore l’alerte',
  },
  ROUVRIR: {
    description: 'L’alerte revient en analyse. Le motif est conservé dans l’historique.',
    etiquette: 'Motif de la réouverture',
    obligatoire: true,
    bouton: 'Rouvrir',
  },
  COMMENTER: {
    description: 'Le commentaire est ajouté à l’historique ; l’état ne change pas.',
    etiquette: 'Commentaire',
    obligatoire: true,
    bouton: 'Ajouter',
  },
  ASSIGNER: {
    description: 'Confiez l’alerte à un autre membre de l’équipe de revue.',
    etiquette: 'Note (facultative)',
    obligatoire: false,
    bouton: 'Assigner',
  },
};

function DialogueAction({
  alerte,
  action,
  fermer,
}: {
  alerte: Schemas['AlerteDetail'];
  action: Action;
  fermer: () => void;
}) {
  const transition = useTransition(alerte.id ?? '');
  const [commentaire, setCommentaire] = useState('');
  const [qualification, setQualification] = useState<Qualification | null>(null);
  const [assignee, setAssignee] = useState('');
  const t = TEXTES[action];
  const commentaireExige = t.obligatoire || (action === 'CLORE' && qualification === 'INCIDENT_CONFIRME');
  const valide =
    (!commentaireExige || commentaire.trim().length > 0) &&
    (action !== 'CLORE' || qualification !== null) &&
    (action !== 'ASSIGNER' || assignee.trim().length > 0);

  const envoyer = () => {
    transition.mutate(
      {
        action,
        version: alerte.version ?? 0,
        ...(commentaire.trim() ? { commentaire: commentaire.trim() } : {}),
        ...(qualification ? { qualification } : {}),
        ...(assignee.trim() ? { assignee: assignee.trim() } : {}),
      },
      { onSuccess: fermer },
    );
  };

  const erreur = transition.error;
  return (
    <Dialogue
      ouvert
      fermer={fermer}
      titre={LIBELLE_ACTION[action]}
      description={t.description}
      pied={
        <>
          <Bouton variante="discret" onClick={fermer}>
            Annuler
          </Bouton>
          <Bouton
            variante={action === 'CLORE' && qualification === 'INCIDENT_CONFIRME' ? 'danger' : 'principal'}
            onClick={envoyer}
            disabled={!valide}
            occupe={transition.isPending}
            icone={ICONE_ACTION[action]}
          >
            {t.bouton}
          </Bouton>
        </>
      }
    >
      {erreur && (
        <Message type="erreur">
          {erreur instanceof ProblemeApi && erreur.status === 409
            ? 'L’alerte a changé entre-temps. Fermez cette fenêtre : la fiche est rechargée avec son nouvel état.'
            : erreur.message}
        </Message>
      )}
      {action === 'CLORE' && (
        <fieldset style={{ border: 0, padding: 0, margin: 0 }}>
          <legend style={{ fontWeight: 600, fontSize: 'var(--t-s)', color: 'var(--encre-2)', marginBottom: 8 }}>
            Qualification
          </legend>
          <div className={s.qualifications}>
            {(['LEGITIME', 'FAUX_POSITIF', 'INCIDENT_CONFIRME'] as Qualification[]).map((x) => (
              <label key={x} className={s.qualification}>
                <input type="radio" name="qualification" value={x} checked={qualification === x} onChange={() => setQualification(x)} />
                <strong>{LIBELLE_QUALIFICATION[x]}</strong>
                <span>{DESCRIPTION_QUALIFICATION[x]}</span>
              </label>
            ))}
          </div>
        </fieldset>
      )}
      {action === 'ASSIGNER' && (
        <Champ etiquette="Identifiant de la personne" aide="Nom d’utilisateur Keycloak, par exemple dpo.demo.">
          {(id, aide) => <input id={id} aria-describedby={aide} className={classeSaisie} value={assignee} onChange={(e) => setAssignee(e.target.value)} />}
        </Champ>
      )}
      <Champ
        etiquette={commentaireExige ? `${t.etiquette} (obligatoire)` : t.etiquette}
        aide={action === 'CLORE' && qualification === 'INCIDENT_CONFIRME' ? 'Décrivez les suites données.' : undefined}
      >
        {(id, aide) => (
          <textarea
            id={id}
            aria-describedby={aide}
            className={classeSaisie}
            value={commentaire}
            maxLength={4000}
            required={commentaireExige}
            onChange={(e) => setCommentaire(e.target.value)}
          />
        )}
      </Champ>
    </Dialogue>
  );
}
