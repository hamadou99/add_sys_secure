import { NavLink, Outlet } from 'react-router-dom';
import type { ReactNode } from 'react';
import s from './Coquille.module.css';
import { Logo } from './Logo';
import { Icone } from './Icone';
import type { NomIcone } from './Icone';
import { useAuth, useIdentite } from '../auth/Auth';
import { useEtablissement } from '../lib/etablissement';
import { useEtablissements } from '../api/hooks';
import { administrationVisible, consultationsVisibles, peut, ROLE_COURT } from '../lib/roles';
import { useTheme } from '../lib/theme';

function Lien({ vers, icone, children, fin }: { vers: string; icone: NomIcone; children: ReactNode; fin?: boolean }) {
  return (
    <NavLink
      to={vers}
      end={fin ?? false}
      className={({ isActive }) => (isActive ? `${s.lien} ${s.lienActif}` : s.lien)}
    >
      <Icone nom={icone} />
      {children}
    </NavLink>
  );
}

function initiales(nom: string) {
  const parties = nom.replace(/[._-]+/g, ' ').trim().split(/\s+/);
  return ((parties[0]?.[0] ?? '') + (parties[1]?.[0] ?? '')).toUpperCase() || '·';
}

export function Coquille() {
  const identite = useIdentite();
  const { deconnecter } = useAuth();
  const { etab, choisir } = useEtablissement();
  const [theme, changerTheme] = useTheme();
  const roles = identite.roles;
  const lecteur = peut(roles, 'alertes');
  const etablissements = useEtablissements(identite.etablissements.length > 0);
  const noms = new Map((etablissements.data ?? []).map((e) => [e.code, e.nom]));

  return (
    <div className={s.coquille}>
      <a className="lien-evitement" href="#contenu">
        Aller au contenu
      </a>
      <aside className={s.barre} aria-label="Navigation principale">
        <NavLink to="/" className={s.marque}>
          <Logo taille={40} />
          <span>
            <span className={s.marqueNom}>Sentinelle</span>
            <span className={s.marqueSous}>Audit des accès</span>
          </span>
        </NavLink>

        {identite.etablissements.length > 0 && !roles.every((r) => r === 'PROFESSIONNEL') && (
          <div className={s.selecteur}>
            <label htmlFor="choix-etablissement">Établissement</label>
            <select
              id="choix-etablissement"
              value={etab ?? ''}
              onChange={(e) => choisir(e.target.value)}
            >
              {identite.etablissements.map((code) => (
                <option key={code} value={code}>
                  {noms.get(code) ?? code}
                </option>
              ))}
            </select>
          </div>
        )}

        <nav className={s.nav}>
          {lecteur && (
            <>
              <p className={s.navGroupe}>Veille</p>
              <Lien vers="/" icone="tableau" fin>
                Tableau de bord
              </Lien>
              <Lien vers="/alertes" icone="alerte">
                Alertes
              </Lien>
            </>
          )}
          {peut(roles, 'mesAlertes') && (
            <>
              <p className={s.navGroupe}>Mon espace</p>
              <Lien vers="/mes-alertes" icone="message">
                Mes alertes
              </Lien>
            </>
          )}
          {(consultationsVisibles(roles) || peut(roles, 'rapportConformite')) && (
            <p className={s.navGroupe}>Explorer</p>
          )}
          {consultationsVisibles(roles) && (
            <Lien vers="/consultations" icone="loupe">
              Consultations
            </Lien>
          )}
          {peut(roles, 'rapportConformite') && (
            <Lien vers="/rapport-conformite" icone="rapport">
              Rapport de conformité
            </Lien>
          )}
          {administrationVisible(roles) && <p className={s.navGroupe}>Administration</p>}
          {peut(roles, 'lots') && (
            <Lien vers="/administration/lots" icone="televerser">
              Lots de données
            </Lien>
          )}
          {peut(roles, 'executions') && (
            <Lien vers="/administration/executions" icone="lecture">
              Exécutions
            </Lien>
          )}
          {peut(roles, 'regles') && (
            <Lien vers="/administration/detections" icone="engrenage">
              Détections
            </Lien>
          )}
          {peut(roles, 'journal') && (
            <Lien vers="/administration/journal" icone="journal">
              Journal d’audit
            </Lien>
          )}
          {peut(roles, 'etablissements') && (
            <Lien vers="/administration/etablissements" icone="calque">
              Établissements
            </Lien>
          )}
        </nav>

        <div className={s.pied}>
          <div className={s.utilisateur}>
            <span className={s.avatar} aria-hidden="true">
              {initiales(identite.nomComplet)}
            </span>
            <span style={{ minWidth: 0 }}>
              <span className={s.utilisateurNom} style={{ display: 'block' }}>
                {identite.nomComplet}
              </span>
              <span className={s.utilisateurRole}>{roles.map((r) => ROLE_COURT[r]).join(' · ') || 'Aucun rôle'}</span>
            </span>
          </div>
          <div className={s.outils}>
            <button
              type="button"
              className={s.outil}
              onClick={() => changerTheme(theme === 'sombre' ? 'clair' : 'sombre')}
              aria-label={theme === 'sombre' ? 'Passer au thème clair' : 'Passer au thème sombre'}
            >
              <Icone nom={theme === 'sombre' ? 'soleil' : 'lune'} taille={16} />
              {theme === 'sombre' ? 'Clair' : 'Sombre'}
            </button>
            <button type="button" className={s.outil} onClick={() => void deconnecter()}>
              <Icone nom="sortie" taille={16} />
              Quitter
            </button>
          </div>
          <p className={s.serment}>Chaque consultation de cet outil est elle-même journalisée.</p>
        </div>
      </aside>
      <main id="contenu" className={s.principal} tabIndex={-1}>
        <Outlet />
      </main>
    </div>
  );
}
