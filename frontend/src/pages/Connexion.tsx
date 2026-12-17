import s from './Connexion.module.css';
import { useAuth } from '../auth/Auth';
import { Logo } from '../ui/Logo';
import { Icone } from '../ui/Icone';
import { Bouton, Message } from '../ui/primitives';

export function Connexion({ erreur }: { erreur?: string }) {
  const { connecter } = useAuth();
  return (
    <div className={s.page}>
      <section className={s.nuit} aria-label="Présentation">
        <div className={s.marque}>
          <Logo taille={44} />
          Sentinelle
        </div>
        <div className={s.accroche}>
          <h1>
            Chaque accès à une donnée sensible doit pouvoir <em>s’expliquer</em>.
          </h1>
          <p>
            Sentinelle relit après coup les journaux du dossier patient et des identités, détecte les
            accès qui méritent une question et conduit leur revue jusqu’à la clôture, sans jamais
            bloquer le soin.
          </p>
          <div className={s.piliers}>
            <div className={s.pilier}>
              <strong>Justifié</strong>
              <span>une relation de soin, une urgence motivée</span>
            </div>
            <div className={s.pilier}>
              <strong>Attribuable</strong>
              <span>une personne, un compte, un rôle</span>
            </div>
            <div className={s.pilier}>
              <strong>Vérifiable</strong>
              <span>une preuve, un journal chaîné</span>
            </div>
          </div>
        </div>
        <svg className={s.oeil} viewBox="0 0 40 40" aria-hidden="true">
          <path d="M6.5 22c3.9-6.2 8.4-9.3 13.5-9.3S29.6 15.8 33.5 22c-3.9 6.2-8.4 9.3-13.5 9.3S10.4 28.2 6.5 22Z" fill="none" stroke="#fff" strokeWidth="0.6" />
          <circle cx="20" cy="22" r="5.2" fill="none" stroke="#f2b544" strokeWidth="0.6" />
          <path d="M9 14.5c3.4-4.3 7-6.5 11-6.5s7.6 2.2 11 6.5" fill="none" stroke="#fff" strokeWidth="0.6" />
        </svg>
      </section>
      <section className={s.formulaire}>
        <div className={s.boite}>
          <div>
            <h2>Connexion</h2>
            <p>Identifiez-vous avec le compte de votre établissement.</p>
          </div>
          {erreur && <Message type="erreur">{erreur}</Message>}
          <Bouton variante="principal" icone="cadenas" onClick={() => void connecter()}>
            Se connecter
          </Bouton>
          <div className={s.mentions}>
            <span>
              <Icone nom="bouclier" taille={16} /> Double authentification pour le DPO, le RSSI et les
              administrateurs.
            </span>
            <span>
              <Icone nom="journal" taille={16} /> Vos consultations dans Sentinelle sont journalisées.
            </span>
            <span>
              <Icone nom="cadenas" taille={16} /> Patients pseudonymisés : aucun nom, aucun contenu
              clinique.
            </span>
          </div>
        </div>
      </section>
    </div>
  );
}
