import { useState } from 'react';
import s from './MesAlertes.module.css';
import { useJustifier, useMesAlertes } from '../api/hooks';
import type { Schemas } from '../api/client';
import { dateHeure, depuis } from '../lib/format';
import { Bouton, Carte, Chargement, EnTetePage, Erreur, Message, Vide, classeSaisie } from '../ui/primitives';
import { Icone } from '../ui/Icone';
import { useIdentite } from '../auth/Auth';

const MIN = 10;
const MAX = 2000;

export function MesAlertes() {
  const q = useMesAlertes();
  const { nomComplet } = useIdentite();
  const prenom = nomComplet.split(/\s+/)[0];
  const enAttente = q.data?.filter((a) => a.statut === 'JUSTIFICATION_DEMANDEE').length ?? 0;

  return (
    <>
      <EnTetePage
        surtitre="Mon espace"
        titre={
          <>
            Bonjour {prenom}, <em>{enAttente ? 'une question vous attend' : 'tout est en ordre'}</em>
          </>
        }
        chapeau={
          enAttente
            ? `${enAttente} demande${enAttente > 1 ? 's' : ''} d’explication sur un accès à un dossier. Quelques phrases suffisent.`
            : 'Aucune demande d’explication en attente.'
        }
      />
      <div className={s.rassurance}>
        <Icone nom="bouclier" taille={22} />
        <p>
          Une demande ne vaut pas reproche : de nombreux accès signalés sont légitimes (urgence,
          remplacement, avis demandé par un collègue). Votre réponse est lue par le délégué à la
          protection des données et conservée avec l’alerte.
        </p>
      </div>
      {q.isPending ? (
        <Carte>
          <Chargement lignes={4} />
        </Carte>
      ) : q.isError ? (
        <Carte>
          <Erreur erreur={q.error} reessayer={() => void q.refetch()} />
        </Carte>
      ) : q.data.length === 0 ? (
        <Carte>
          <Vide titre="Aucune demande">Lorsqu’une explication vous sera demandée, elle apparaîtra ici.</Vide>
        </Carte>
      ) : (
        <div className={s.liste}>
          {q.data.map((a) => (
            <Demande key={a.id} alerte={a} />
          ))}
        </div>
      )}
    </>
  );
}

function Demande({ alerte: a }: { alerte: Schemas['AlerteProfessionnel'] }) {
  const [texte, setTexte] = useState('');
  const justifier = useJustifier();
  const longueur = texte.trim().length;
  const recue = a.statut === 'JUSTIFICATION_RECUE';
  const champ = `reponse-${a.id}`;

  return (
    <Carte corps={false} className={s.demande}>
      <div className={s.haut}>
        <span className={s.quand}>Demandée {depuis(a.demandeLe)}</span>
      </div>
      <h2 className={s.titre}>{a.libelle}</h2>
      <p className={s.evenement}>
        <Icone nom="horloge" />
        <span>
          Accès du <strong>{dateHeure(a.horodatageEvenement)}</strong>. {a.details}
        </span>
      </p>
      {a.messageDemande && (
        <div className={s.messageDpo}>
          <p>Message de l’équipe de revue</p>
          <p>{a.messageDemande}</p>
        </div>
      )}
      {recue ? (
        <div className={s.recue} role="status">
          <Icone nom="check" /> Merci, votre réponse a bien été transmise.
        </div>
      ) : (
        <form
          style={{ display: 'grid', gap: 12 }}
          onSubmit={(e) => {
            e.preventDefault();
            if (longueur >= MIN) justifier.mutate({ id: a.id ?? '', texte: texte.trim() });
          }}
        >
          <label htmlFor={champ} style={{ fontWeight: 600 }}>
            Votre explication
          </label>
          <textarea
            id={champ}
            className={classeSaisie}
            value={texte}
            maxLength={MAX}
            placeholder="Par exemple : patient transféré depuis les urgences, avis demandé par le Dr Diallo."
            aria-describedby={`${champ}-aide`}
            onChange={(e) => setTexte(e.target.value)}
          />
          {justifier.isError && <Message type="erreur">{justifier.error.message}</Message>}
          <div className={s.pied}>
            <span id={`${champ}-aide`} className={s.compteur}>
              {longueur < MIN ? `Au moins ${MIN} caractères` : `${longueur} / ${MAX}`}
            </span>
            <Bouton type="submit" variante="principal" icone="fleche" disabled={longueur < MIN} occupe={justifier.isPending}>
              Envoyer ma réponse
            </Bouton>
          </div>
        </form>
      )}
    </Carte>
  );
}
