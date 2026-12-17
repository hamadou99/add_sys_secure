import { useEffect } from 'react';
import { Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import type { ReactNode } from 'react';
import { CHEMIN_RETOUR, useAuth, useIdentite } from './auth/Auth';
import { FournisseurEtablissement, useEtablissement } from './lib/etablissement';
import { peut } from './lib/roles';
import type { Droit } from './lib/roles';
import { Coquille } from './ui/Coquille';
import { Carte, Chargement, Vide } from './ui/primitives';
import { Logo } from './ui/Logo';
import { Connexion } from './pages/Connexion';
import { TableauDeBord } from './pages/TableauDeBord';
import { Alertes } from './pages/Alertes';
import { AlerteDetail } from './pages/AlerteDetail';
import { MesAlertes } from './pages/MesAlertes';
import { Consultations } from './pages/Consultations';
import { RapportConformite } from './pages/RapportConformite';
import { Lots } from './pages/admin/Lots';
import { Executions } from './pages/admin/Executions';
import { Detections } from './pages/admin/Detections';
import { Journal } from './pages/admin/Journal';
import { Etablissements } from './pages/admin/Etablissements';

/** Écran réservé : refuse proprement si le rôle manque (le serveur refuserait aussi). */
function Garde({ droits, etab = true, children }: { droits: Droit[]; etab?: boolean; children: ReactNode }) {
  const { roles } = useIdentite();
  const { etab: courant } = useEtablissement();
  if (!droits.some((d) => peut(roles, d)))
    return (
      <Carte>
        <Vide titre="Cet espace ne vous est pas ouvert">
          Votre rôle ne donne pas accès à cette page. Si vous pensez qu’il s’agit d’une erreur,
          adressez-vous à l’administrateur de votre établissement.
        </Vide>
      </Carte>
    );
  if (etab && !courant)
    return (
      <Carte>
        <Vide titre="Aucun établissement">Votre compte n’est rattaché à aucun établissement.</Vide>
      </Carte>
    );
  return <>{children}</>;
}

function Accueil() {
  const { roles } = useIdentite();
  if (peut(roles, 'tableauDeBord'))
    return (
      <Garde droits={['tableauDeBord']}>
        <TableauDeBord />
      </Garde>
    );
  if (peut(roles, 'mesAlertes')) return <Navigate to="/mes-alertes" replace />;
  if (peut(roles, 'etablissements')) return <Navigate to="/administration/etablissements" replace />;
  return (
    <Carte>
      <Vide titre="Aucun rôle Sentinelle">
        Votre compte est authentifié mais n’a aucun rôle dans Sentinelle. L’administrateur peut vous en
        attribuer un dans Keycloak.
      </Vide>
    </Carte>
  );
}

export function Routage() {
  return (
    <Routes>
      <Route element={<Coquille />}>
        <Route index element={<Accueil />} />
        <Route path="alertes" element={<Garde droits={['alertes']}><Alertes /></Garde>} />
        <Route path="alertes/:id" element={<Garde droits={['alertes']} etab={false}><AlerteDetail /></Garde>} />
        <Route path="mes-alertes" element={<Garde droits={['mesAlertes']} etab={false}><MesAlertes /></Garde>} />
        <Route
          path="consultations"
          element={
            <Garde droits={['equipeSoin', 'pisteAudit', 'politiques', 'accesRefuses', 'statistiques']}>
              <Consultations />
            </Garde>
          }
        />
        <Route
          path="rapport-conformite"
          element={<Garde droits={['rapportConformite']}><RapportConformite /></Garde>}
        />
        <Route path="administration/lots" element={<Garde droits={['lots']}><Lots /></Garde>} />
        <Route path="administration/executions" element={<Garde droits={['executions']}><Executions /></Garde>} />
        <Route path="administration/detections" element={<Garde droits={['regles']}><Detections /></Garde>} />
        <Route path="administration/journal" element={<Garde droits={['journal']}><Journal /></Garde>} />
        <Route
          path="administration/etablissements"
          element={<Garde droits={['etablissements']} etab={false}><Etablissements /></Garde>}
        />
        <Route
          path="*"
          element={
            <Carte>
              <Vide titre="Page introuvable">Cette adresse ne correspond à aucun écran de Sentinelle.</Vide>
            </Carte>
          }
        />
      </Route>
    </Routes>
  );
}

function Attente() {
  return (
    <div style={{ minHeight: '100vh', display: 'grid', placeItems: 'center' }} role="status" aria-live="polite">
      <div style={{ display: 'grid', justifyItems: 'center', gap: 16, color: 'var(--encre-3)' }}>
        <Logo taille={56} />
        <span>Ouverture de la session…</span>
        <div style={{ width: 160 }}>
          <Chargement lignes={1} libelle="Ouverture de la session" />
        </div>
      </div>
    </div>
  );
}

export function App() {
  const { etat, retour } = useAuth();
  const navigate = useNavigate();
  const { pathname } = useLocation();
  useEffect(() => {
    if (etat.phase === 'connecte' && pathname === CHEMIN_RETOUR) {
      navigate(retour && retour !== CHEMIN_RETOUR ? retour : '/', { replace: true });
    }
  }, [etat.phase, pathname, retour, navigate]);
  if (etat.phase === 'chargement') return <Attente />;
  if (etat.phase === 'anonyme') return <Connexion {...(etat.erreur ? { erreur: etat.erreur } : {})} />;
  return (
    <FournisseurEtablissement disponibles={etat.identite.etablissements}>
      <Routage />
    </FournisseurEtablissement>
  );
}
