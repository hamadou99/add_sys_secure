"""Générateur de jeu pivot synthétique, complet et cohérent (lot 4, L4.1 et L4.2).

Produit, dans --sortie, les douze fichiers du format pivot (docs/04 §2) d'un hôpital fictif,
plus attendu.csv (« code;sujet_id ») : la vérité terrain des anomalies injectées.

    python tools/generer_jeu_synthetique.py --agents 1500 --patients 60000 --jours 30 \\
        --acces 100000 --graine 42 --taux-anomalies 0.02 --sortie target/synthetique

Principes
- Déterministe : mêmes paramètres, mêmes octets (random.Random(graine), aucun ordre de set).
- Aucune donnée réelle : noms fictifs (combinaisons aléatoires), patients pseudonymisés HX-…
- Les accès normaux sont construits pour ne déclencher AUCUNE détection avec les paramètres par
  défaut (seuil = 50, dateReference = --reference, joursInactivite = 90) :
  relation de soin valide à l'instant de l'accès (individuelle pour les consultations,
  collective pour les urgences, les séjours et les analyses), catégorie sensible seulement
  dans le service compétent, compte personnel, justification en urgence, au plus 40 dossiers
  distincts par personne et par jour, aucun accès après un départ, rôles techniques limités
  aux données administratives, comptes des partants désactivés.
- Chaque anomalie est construite pour déclencher son code et lui seul, sauf A05 qui déclenche
  aussi A01 (rôle technique sans relation de soin : cumul voulu, comme A-0011 dans
  data/samples/pivot). attendu.csv liste toutes les alertes attendues, cumuls compris.

Taux d'anomalies (t = --taux-anomalies, au moins un cas par code)
- A01, A02, A03, A04, A05, A07, A08 : round(t × acces / 8) accès chacun ;
- A06 : round(t × agents / 4) personnes, chacune avec une journée de seuil + 1 à seuil + 15
  dossiers distincts ;
- B01, B02, B03, B07 : round(t × agents / 5) comptes ou personnes chacun ;
- B04, B05, B06 : round(t × sessions) sessions chacun (sessions = max(10, agents / 3)).
Le nombre total de lignes d'acces.csv est exactement --acces.
"""
import argparse
import csv
import random
import sys
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from pathlib import Path

# --- Référentiels --------------------------------------------------------------------------

# (service_id, libellé, rattaché à, poids dans l'effectif, préfixe de poste)
SERVICES = [
    ("hopital", "Centre hospitalier synthétique Sentinelle (fictif)", "", 0, "DIR"),
    ("urgences", "Service des urgences", "hopital", 14, "URG"),
    ("medecine", "Médecine interne", "hopital", 16, "MED"),
    ("chirurgie", "Chirurgie", "hopital", 14, "CHI"),
    ("pediatrie", "Pédiatrie", "hopital", 10, "PED"),
    ("maternite", "Maternité", "hopital", 9, "MAT"),
    ("psychiatrie", "Psychiatrie", "hopital", 7, "PSY"),
    ("unite_crise", "Unité de crise psychiatrique", "psychiatrie", 3, "CRI"),
    ("infectiologie", "Maladies infectieuses", "hopital", 7, "INF"),
    ("laboratoire", "Laboratoire de biologie médicale", "hopital", 7, "LAB"),
    ("dsi", "Direction des systèmes d'information", "hopital", 5, "DSI"),
]
POSTE = {s[0]: s[4] for s in SERVICES}
PARENT = {s[0]: s[2] for s in SERVICES}
SERVICES_SOIN = ["urgences", "medecine", "chirurgie", "pediatrie", "maternite", "psychiatrie",
                 "unite_crise", "infectiologie"]
SERVICES_SEJOUR = ["medecine", "chirurgie", "pediatrie", "maternite", "psychiatrie", "infectiologie"]

CATEGORIES = [
    ("donnees_administratives", "données administratives", 1, ""),
    ("donnees_cliniques", "données cliniques", 2, ""),
    ("donnees_psychiatriques", "données psychiatriques", 3, "psychiatrie"),
    ("donnees_vih", "données VIH", 3, "infectiologie"),
    ("donnees_genetiques", "données génétiques", 3, "laboratoire"),
]
# Catégorie sensible propre à un service (et aux unités qui en relèvent).
SENSIBLE_DU_SERVICE = {"psychiatrie": "donnees_psychiatriques", "unite_crise": "donnees_psychiatriques",
                       "infectiologie": "donnees_vih", "laboratoire": "donnees_genetiques"}

ROLES = [
    ("role_medecin", "rôle médecin", "CLINIQUE"),
    ("role_infirmier", "rôle infirmier", "CLINIQUE"),
    ("role_sage_femme", "rôle sage-femme", "CLINIQUE"),
    ("role_biologiste", "rôle biologiste", "CLINIQUE"),
    ("role_admin_systeme", "rôle administrateur système", "TECHNIQUE"),
    ("role_auditeur", "rôle auditeur", "TECHNIQUE"),
    ("role_gestion_habilitations", "rôle gestion des habilitations", "TECHNIQUE"),
]
ROLES_INCOMPATIBLES = [("role_admin_systeme", "role_auditeur"),
                       ("role_gestion_habilitations", "role_auditeur")]
POLITIQUES = [
    ("POL-01", "PERMISSION", "role_medecin", "donnees_cliniques", "read",
     "Les médecins lisent les données cliniques de leurs patients"),
    ("POL-02", "PERMISSION", "role_infirmier", "donnees_cliniques", "read",
     "Les infirmiers lisent les données cliniques de leurs patients"),
    ("POL-03", "PERMISSION", "role_sage_femme", "donnees_cliniques", "read",
     "Les sages-femmes lisent les données cliniques de leurs patientes"),
    ("POL-04", "PERMISSION", "role_biologiste", "donnees_genetiques", "read",
     "Les biologistes lisent les données génétiques"),
    ("POL-05", "PERMISSION", "role_medecin", "donnees_psychiatriques", "read",
     "Les médecins lisent les données sensibles de leurs patients"),
    ("POL-06", "PERMISSION", "role_auditeur", "donnees_administratives", "read",
     "Les auditeurs lisent les données administratives"),
    ("POL-07", "INTERDICTION", "role_admin_systeme", "donnees_cliniques", "read",
     "Les administrateurs système ne lisent pas les données de santé"),
    ("POL-08", "INTERDICTION", "role_medecin", "donnees_vih", "export",
     "Personne n'exporte des données sensibles"),
]
SYSTEMES = [("dpi", "Dossier patient informatisé"), ("annuaire", "Annuaire des identités"),
            ("sauvegarde", "Serveur de sauvegarde"), ("base_dpi", "Base de données du DPI"),
            ("reseau", "Équipements réseau")]
SYSTEMES_PRIVILEGIES = ["annuaire", "sauvegarde", "base_dpi", "reseau"]

PRENOMS = ["Aminata", "Ousmane", "Khady", "Ibrahima", "Mamadou", "Fatou", "Seynabou", "Abdoulaye",
           "Ndeye", "Cheikh", "Moussa", "Awa", "Pape", "Mariama", "Modou", "Coumba", "Aliou", "Astou",
           "Babacar", "Rokhaya", "Lamine", "Sokhna", "Malick", "Adama", "Bineta", "Souleymane",
           "Dieynaba", "Assane", "Yacine", "Oumar", "Marème", "Serigne", "Aïssatou", "Thierno",
           "Penda", "El Hadji", "Nafissatou", "Ismaïla", "Khadija", "Daouda"]
NOMS = ["Diop", "Fall", "Sarr", "Ndoye", "Ba", "Sène", "Gueye", "Cissé", "Mbaye", "Diallo", "Kane",
        "Thiam", "Ndiaye", "Faye", "Sow", "Diouf", "Niang", "Seck", "Wade", "Camara", "Touré", "Sy",
        "Dieng", "Kandé", "Badji", "Mendy", "Sambou", "Diatta", "Lo", "Mbengue", "Sall", "Dème",
        "Ly", "Tall", "Barry", "Konaté", "Coly", "Goudiaby", "Faty", "Diagne"]
JUSTIFICATIONS = [
    "Patient admis en urgence vitale, antécédents nécessaires.",
    "Détresse respiratoire, traitement en cours à vérifier.",
    "Patient inconscient, recherche d'allergies.",
    "Polytraumatisé, groupe sanguin et antécédents.",
    "Transfert depuis un autre service, continuité des soins.",
]

DUREE_MAX_SESSIONS = [60, 120, 240]
PLAFOND_NORMAL_PAR_JOUR = 40  # dossiers distincts par personne et par jour, accès normaux


def fmt(t: datetime) -> str:
    return t.strftime("%Y-%m-%dT%H:%M:%SZ")


def lire_instant(texte: str) -> datetime:
    if not texte.endswith("Z"):
        raise argparse.ArgumentTypeError(f"instant UTC attendu (suffixe Z) : {texte}")
    return datetime.fromisoformat(texte[:-1]).replace(tzinfo=timezone.utc)


def lignee(service: str) -> list[str]:
    """Le service et les services dont il relève (chemin hao:membreDe/hao:estRattacheA*)."""
    sortie = []
    while service:
        sortie.append(service)
        service = PARENT[service]
    return sortie


# --- Modèle en mémoire -----------------------------------------------------------------------

@dataclass
class Personne:
    id: str
    nom: str
    service: str
    roles: list
    arrivee: datetime
    depart: datetime | None = None
    pseudo: str = ""          # dossier personnel (agent également patient)
    compte: str = ""          # compte DPI personnel
    disponible: bool = True   # peut produire des accès normaux

    @property
    def clinique(self) -> bool:
        return self.service != "dsi"

    def present(self, t: datetime) -> bool:
        return self.disponible and (self.depart is None or t < self.depart)


@dataclass
class Compte:
    id: str
    login: str
    systeme: str
    proprietaire: str
    privilegie: bool
    actif: bool
    derniere_connexion: datetime | None = None


@dataclass
class Relation:
    patient: str
    professionnel: str
    service: str
    debut: datetime
    fin: datetime | None
    id: str = ""

    def couvre(self, personne: Personne, t: datetime) -> bool:
        if self.debut > t or (self.fin is not None and self.fin < t):
            return False
        if self.professionnel:
            return self.professionnel == personne.id
        return self.service in lignee(personne.service)


@dataclass
class Acces:
    t: datetime
    personne: str
    compte: str
    patient: str
    categorie: str
    action: str = "read"
    contexte: str = "NORMAL"
    decision: str = "ACCORDE"
    justification: str = ""
    poste: str = ""
    codes: tuple = ()
    id: str = ""


@dataclass
class Session:
    compte: str
    debut: datetime
    duree_min: int
    duree_max: int
    approbateur: str
    codes: tuple = ()
    id: str = ""


@dataclass
class Jeu:
    personnes: list = field(default_factory=list)
    comptes: list = field(default_factory=list)
    patients: list = field(default_factory=list)      # pseudos, dans l'ordre des dossiers
    relations: list = field(default_factory=list)
    acces: list = field(default_factory=list)
    sessions: list = field(default_factory=list)
    attendu: list = field(default_factory=list)       # (code, sujet_id) hors accès et sessions


class Generateur:
    def __init__(self, args):
        self.a = args
        self.rng = random.Random(args.graine)
        self.reference = args.reference
        self.debut = self.reference - timedelta(days=args.jours)
        self.date_limite = self.reference - timedelta(days=args.jours_inactivite)
        self.jeu = Jeu()
        self.par_id = {}
        self.relations_patient = {}   # pseudo -> [Relation]
        self.jour = {}                # (personne, AAAA-MM-JJ) -> set(pseudo)
        self.n_comptes = 0
        self.utilises = set()         # patients déjà pris par une anomalie
        self.interdits = set()        # (personne, patient) : A04 sans relation individuelle
        self.cache_porteurs = {}

    # -- utilitaires --
    def instant(self, de: datetime, a: datetime) -> datetime:
        secondes = int((a - de).total_seconds())
        return de + timedelta(seconds=self.rng.randrange(max(1, secondes)))

    def pseudo(self) -> str:
        return f"HX-{self.rng.getrandbits(64):016x}"

    def nouveau_compte(self, login, systeme, proprietaire, privilegie, actif=True):
        self.n_comptes += 1
        c = Compte(f"C-{self.n_comptes:05d}", login, systeme, proprietaire, privilegie, actif)
        self.jeu.comptes.append(c)
        return c

    def ajouter_relation(self, r: Relation) -> Relation:
        self.jeu.relations.append(r)
        self.relations_patient.setdefault(r.patient, []).append(r)
        return r

    def couvert(self, personne: Personne, pseudo: str, t: datetime) -> bool:
        return any(r.couvre(personne, t) for r in self.relations_patient.get(pseudo, ()))

    def nb_jour(self, personne: Personne, t: datetime, pseudo: str | None = None) -> int:
        vus = self.jour.get((personne.id, t.date().isoformat()), set())
        return len(vus) + (1 if pseudo is not None and pseudo not in vus else 0)

    def ajouter_acces(self, a: Acces) -> Acces:
        p = self.par_id[a.personne]
        if not a.poste:
            a.poste = f"PC-{POSTE[p.service]}-{self.rng.randrange(1, 25):02d}"
        self.jeu.acces.append(a)
        self.jour.setdefault((a.personne, a.t.date().isoformat()), set()).add(a.patient)
        return a

    def patient_libre(self) -> str:
        """Patient (non membre du personnel) tiré au hasard."""
        return self.rng.choice(self.patients_externes)

    def patient_frais(self) -> str:
        """Patient externe qu'aucune autre anomalie n'utilise : les relations qu'une anomalie
        ajoute ne peuvent pas couvrir l'accès d'une autre."""
        while True:
            pseudo = self.patient_libre()
            if pseudo not in self.utilises:
                self.utilises.add(pseudo)
                return pseudo

    # -- étapes --
    def personnes(self):
        poids = [(s[0], s[3]) for s in SERVICES if s[3]]
        total = sum(w for _, w in poids)
        effectifs = {s: max(2, round(self.a.agents * w / total)) for s, w in poids}
        effectifs["dsi"] = max(8, effectifs["dsi"])
        ecart = self.a.agents - sum(effectifs.values())
        effectifs["medecine"] += ecart
        if effectifs["medecine"] < 2:
            raise SystemExit("--agents trop petit (au moins 60)")
        n = 0
        for service, _ in poids:
            for i in range(effectifs[service]):
                n += 1
                if service == "dsi":
                    role = ["role_admin_systeme", "role_auditeur", "role_gestion_habilitations"][i % 3]
                elif service == "laboratoire":
                    role = "role_biologiste" if i % 4 else "role_medecin"
                elif service == "maternite":
                    role = ["role_medecin", "role_sage_femme", "role_infirmier", "role_sage_femme"][i % 4]
                else:
                    role = "role_medecin" if i % 3 == 0 else "role_infirmier"
                nom = f"{self.rng.choice(PRENOMS)} {self.rng.choice(NOMS)}"
                arrivee = self.instant(datetime(2005, 1, 1, tzinfo=timezone.utc),
                                       self.debut - timedelta(days=60))
                p = Personne(f"P-{n:05d}", nom, service, [role], arrivee)
                self.jeu.personnes.append(p)
                self.par_id[p.id] = p
        # Agents également patients de l'établissement (5 %) : dossier personnel (A04).
        for p in self.jeu.personnes:
            if self.rng.random() < 0.05:
                p.pseudo = self.pseudo()
        # Comptes DPI personnels.
        for p in self.jeu.personnes:
            login = p.nom.split()[0][0].lower() + p.id[2:]
            p.compte = self.nouveau_compte(login, "dpi", p.id, False).id
        # Départs normaux (1 % des cliniciens) : compte désactivé, aucun accès après le départ.
        for p in self.cliniciens():
            if self.rng.random() < 0.01:
                p.depart = self.instant(self.debut - timedelta(days=60), self.reference - timedelta(days=1))
                self.compte_de(p).actif = False

    def cliniciens(self):
        if not hasattr(self, "_cliniciens"):
            self._cliniciens = [p for p in self.jeu.personnes if p.clinique]
        return self._cliniciens

    def compte_de(self, p: Personne) -> Compte:
        return self.jeu.comptes[int(p.compte[2:]) - 1]

    def patients(self):
        staff = [p.pseudo for p in self.jeu.personnes if p.pseudo]
        externes = [self.pseudo() for _ in range(self.a.patients - len(staff))]
        self.patients_externes = externes
        self.jeu.patients = externes + staff
        self.staff_patients = [p for p in self.jeu.personnes if p.pseudo]

    def comptes_privilegies(self):
        admins = [p for p in self.jeu.personnes
                  if p.service == "dsi" and p.roles[0] != "role_auditeur"]
        self.admins = admins
        self.privilegies = []
        for p in admins:
            for systeme in self.rng.sample(SYSTEMES_PRIVILEGIES, self.rng.randint(1, 2)):
                c = self.nouveau_compte(f"adm-{systeme}-{p.id[2:]}", systeme, p.id, True)
                self.privilegies.append(c)

    def reserver(self, nombre: int, candidats: list) -> list:
        """Tire des personnes encore libres et les retire du tirage des anomalies suivantes."""
        libres = [p for p in candidats if p.id not in self.reserves]
        choix = self.rng.sample(libres, min(nombre, len(libres)))
        self.reserves.update(p.id for p in choix)
        return choix

    # -- anomalies « personne » et « compte », posées avant les accès normaux --
    def anomalies_referentiel(self):
        t = self.a.taux_anomalies
        n = max(1, round(t * self.a.agents / 5))
        self.reserves = set()
        sans_depart = [p for p in self.cliniciens() if p.depart is None and not p.pseudo]

        # B07 : compte actif sans connexion depuis plus de joursInactivite ; aucun accès.
        for p in self.reserver(n, sans_depart):
            p.disponible = False
            self.compte_de(p).derniere_connexion = self.instant(
                self.date_limite - timedelta(days=150), self.date_limite - timedelta(days=1))
            self.jeu.attendu.append(("B07", p.compte))

        # B01 : départ passé, compte resté actif ; aucun accès après le départ.
        bas = max(self.debut - timedelta(days=45), self.date_limite + timedelta(days=10))
        for p in self.reserver(n, sans_depart):
            p.depart = self.instant(bas, self.reference - timedelta(days=2))
            self.jeu.attendu.append(("B01", p.compte))

        # A07 (préparation) : partants dont le compte est désactivé, mais qui accèdent encore.
        n_acces = max(1, round(t * self.a.acces / 8))
        self.partants_a07 = self.reserver(max(1, n_acces // 10), sans_depart)
        for p in self.partants_a07:
            p.depart = self.instant(self.debut + timedelta(days=3), self.reference - timedelta(days=5))
            self.compte_de(p).actif = False

        # B02 : comptes à privilèges actifs sans propriétaire.
        for i in range(n):
            c = self.nouveau_compte(f"svc-{SYSTEMES_PRIVILEGIES[i % 4]}-{i + 1:03d}",
                                    SYSTEMES_PRIVILEGIES[i % 4], "", True)
            self.jeu.attendu.append(("B02", c.id))

        # B03 : cumul de rôles incompatibles (personnel de la DSI).
        dsi = [p for p in self.jeu.personnes if p.service == "dsi" and p.roles[0] != "role_auditeur"]
        for p in self.reserver(n, dsi):
            p.roles.append("role_auditeur")
            self.jeu.attendu.append(("B03", p.id))

        # Comptes partagés d'un poste de soin, sans propriétaire ni privilège (A08).
        self.comptes_partages = [
            self.nouveau_compte(f"poste-{s}", "dpi", "", False).id for s in ["urgences", "medecine"]]

    # -- relations de soin des épisodes normaux --
    def episodes(self, nombre: int):
        self.episodes_normaux = []
        membres = {s: [p for p in self.jeu.personnes if p.service == s] for s, *_ in SERVICES}
        self.membres = membres
        while len(self.episodes_normaux) < nombre:
            pseudo = self.patient_libre()
            debut = self.instant(self.debut - timedelta(days=5), self.reference - timedelta(hours=2))
            tirage = self.rng.random()
            if tirage < 0.30:
                r = Relation(pseudo, "", "urgences", debut, debut + timedelta(hours=self.rng.randint(2, 24)))
            elif tirage < 0.60:
                r = Relation(pseudo, "", self.rng.choice(SERVICES_SEJOUR), debut,
                             debut + timedelta(days=self.rng.randint(1, 10)))
            elif tirage < 0.70:
                r = Relation(pseudo, "", "laboratoire", debut, debut + timedelta(days=self.rng.randint(1, 3)))
            else:
                pro = self.rng.choice([p for s in SERVICES_SOIN for p in membres[s]])
                fin = None if self.rng.random() < 0.5 else debut + timedelta(days=self.rng.randint(1, 30))
                r = Relation(pseudo, pro.id, "", debut, fin)
            if (r.fin or self.reference) <= self.debut:
                continue
            self.episodes_normaux.append(self.ajouter_relation(r))

    def porteurs(self, r: Relation) -> list:
        if r.professionnel:
            return [self.par_id[r.professionnel]]
        if r.service not in self.cache_porteurs:
            self.cache_porteurs[r.service] = [
                p for s, *_ in SERVICES if r.service in lignee(s) for p in self.membres[s]]
        return self.cache_porteurs[r.service]

    def categorie_normale(self, p: Personne) -> str:
        x = self.rng.random()
        sensible = SENSIBLE_DU_SERVICE.get(p.service)
        if sensible and x < 0.25:
            return sensible
        return "donnees_administratives" if x > 0.80 else "donnees_cliniques"

    def acces_normaux(self, nombre: int):
        produits = 0
        dsi = [p for p in self.jeu.personnes if p.service == "dsi"]
        while produits < nombre:
            x = self.rng.random()
            if x < 0.01:
                # Personnel de la DSI : données administratives seulement, sans relation de soin.
                p = self.rng.choice(dsi)
                t = self.instant(self.debut, self.reference)
                pseudo = self.patient_libre()
                if not p.present(t) or self.nb_jour(p, t, pseudo) > PLAFOND_NORMAL_PAR_JOUR:
                    continue
                self.ajouter_acces(Acces(t, p.id, p.compte, pseudo, "donnees_administratives"))
                produits += 1
                continue
            if x < 0.015 and self.staff_patients:
                # Dossier d'un collègue, avec une relation de soin individuelle : ni A01 ni A04.
                patient = self.rng.choice(self.staff_patients)
                p = self.rng.choice(self.cliniciens())
                t = self.instant(self.debut, self.reference)
                if (p is patient or (p.id, patient.pseudo) in self.interdits or not p.present(t)
                        or self.nb_jour(p, t, patient.pseudo) > PLAFOND_NORMAL_PAR_JOUR):
                    continue
                self.ajouter_relation(Relation(patient.pseudo, p.id, "", t - timedelta(days=1), None))
                self.ajouter_acces(Acces(t, p.id, p.compte, patient.pseudo, "donnees_cliniques"))
                produits += 1
                continue
            r = self.rng.choice(self.episodes_normaux)
            de, a = max(r.debut, self.debut), min(r.fin or self.reference, self.reference)
            t = self.instant(de, a)
            p = self.rng.choice(self.porteurs(r))
            if not p.present(t) or self.nb_jour(p, t, r.patient) > PLAFOND_NORMAL_PAR_JOUR:
                continue
            acces = Acces(t, p.id, p.compte, r.patient, self.categorie_normale(p))
            y = self.rng.random()
            acces.action = "read" if y < 0.85 else ("modify" if y < 0.99 else "export")
            if r.service == "urgences" and self.rng.random() < 0.15:
                acces.contexte = "URGENCE"
                acces.justification = self.rng.choice(JUSTIFICATIONS)
            if self.rng.random() < 0.03:
                acces.decision = "REFUSE"
            self.ajouter_acces(acces)
            produits += 1

    # -- anomalies d'accès (L4.2) --
    def clinicien_disponible(self, t: datetime, pseudo: str, services=None) -> Personne:
        while True:
            p = self.rng.choice(self.cliniciens())
            if (p.id not in self.reserves and p.present(t) and (services is None or p.service in services)
                    and p.pseudo != pseudo and self.nb_jour(p, t, pseudo) <= PLAFOND_NORMAL_PAR_JOUR):
                return p

    def anomalies_acces(self) -> int:
        t_ = self.a.taux_anomalies
        n = max(1, round(t_ * self.a.acces / 8))
        produits = 0

        def instant():
            return self.instant(self.debut, self.reference)

        # A01 : accès en soin normal sans relation valide (aucune, terminée, ou d'un autre service).
        for i in range(n):
            t, pseudo = instant(), self.patient_frais()
            p = self.clinicien_disponible(t, pseudo, ["medecine", "chirurgie", "pediatrie", "maternite"])
            while self.couvert(p, pseudo, t):  # un épisode normal couvre déjà cet accès
                t, pseudo = instant(), self.patient_frais()
                p = self.clinicien_disponible(t, pseudo, ["medecine", "chirurgie", "pediatrie", "maternite"])
            if i % 3 == 1:
                fin = t - timedelta(days=self.rng.randint(1, 20))
                self.ajouter_relation(Relation(pseudo, p.id, "", fin - timedelta(days=30), fin))
            elif i % 3 == 2:
                self.ajouter_relation(Relation(pseudo, "", "urgences", t - timedelta(hours=3), t + timedelta(hours=3)))
            self.ajouter_acces(Acces(t, p.id, p.compte, pseudo, "donnees_cliniques", codes=("A01",)))
            produits += 1

        # A02 : accès d'urgence accordé sans justification (relation collective des urgences).
        for _ in range(n):
            t, pseudo = instant(), self.patient_frais()
            p = self.clinicien_disponible(t, pseudo, ["urgences"])
            self.ajouter_relation(Relation(pseudo, "", "urgences", t - timedelta(hours=2), t + timedelta(hours=6)))
            self.ajouter_acces(Acces(t, p.id, p.compte, pseudo, "donnees_cliniques", contexte="URGENCE",
                                     codes=("A02",)))
            produits += 1

        # A03 : donnée sensible consultée hors du service compétent (relation individuelle valide).
        for i in range(n):
            t, pseudo = instant(), self.patient_frais()
            categorie = "donnees_psychiatriques" if i % 2 else "donnees_vih"
            competent = "psychiatrie" if i % 2 else "infectiologie"
            autres = [s for s in SERVICES_SOIN if competent not in lignee(s)]
            p = self.clinicien_disponible(t, pseudo, autres)
            self.ajouter_relation(Relation(pseudo, p.id, "", t - timedelta(days=2), None))
            self.ajouter_acces(Acces(t, p.id, p.compte, pseudo, categorie, codes=("A03",)))
            produits += 1

        # A04 : son propre dossier, ou celui d'un collègue sans relation individuelle.
        cliniciens_patients = [p for p in self.staff_patients
                               if p.clinique and p.id not in self.reserves and p.depart is None and p.disponible]
        for i in range(n):
            t = instant()
            if i % 2 and cliniciens_patients:
                p = self.rng.choice(cliniciens_patients)
                while self.nb_jour(p, t, p.pseudo) > PLAFOND_NORMAL_PAR_JOUR:
                    t = instant()
                pseudo = p.pseudo
            else:
                collegue = self.rng.choice(self.staff_patients)
                pseudo = collegue.pseudo
                p = self.clinicien_disponible(t, pseudo)
                while any(r.professionnel == p.id for r in self.relations_patient.get(pseudo, ())):
                    p = self.clinicien_disponible(t, pseudo)
                self.interdits.add((p.id, pseudo))
            self.ajouter_acces(Acces(t, p.id, p.compte, pseudo, "donnees_cliniques", codes=("A04",)))
            produits += 1

        # A05 : rôle uniquement technique sur des données de santé ; sans relation de soin, donc A01 aussi.
        techniques = [p for p in self.jeu.personnes if p.service == "dsi" and p.id not in self.reserves]
        for _ in range(n):
            t, pseudo = instant(), self.patient_frais()
            p = self.rng.choice(techniques)
            self.ajouter_acces(Acces(t, p.id, p.compte, pseudo, "donnees_cliniques", codes=("A01", "A05")))
            produits += 1

        # A07 : accès après le départ (compte désactivé trop tard), relation individuelle valide.
        for i in range(n):
            p = self.partants_a07[i % len(self.partants_a07)]
            t = self.instant(p.depart + timedelta(minutes=1), self.reference)
            pseudo = self.patient_frais()
            self.ajouter_relation(Relation(pseudo, p.id, "", p.depart - timedelta(days=10), None))
            self.ajouter_acces(Acces(t, p.id, p.compte, pseudo, "donnees_cliniques", codes=("A07",)))
            produits += 1

        # A08 : compte d'un collègue, ou compte partagé d'un poste, relation de soin valide.
        for i in range(n):
            t, pseudo = instant(), self.patient_frais()
            p = self.clinicien_disponible(t, pseudo)
            self.ajouter_relation(Relation(pseudo, p.id, "", t - timedelta(days=1), None))
            if i % 2:
                compte = self.rng.choice(self.comptes_partages)
            else:
                autre = self.clinicien_disponible(t, pseudo, [p.service])
                while autre is p:
                    autre = self.clinicien_disponible(t, pseudo, [p.service])
                compte = autre.compte
            self.ajouter_acces(Acces(t, p.id, compte, pseudo, "donnees_cliniques", codes=("A08",)))
            produits += 1

        # A06 : une journée au-delà du seuil (relations collectives valides : aucune autre cause).
        n_a06 = max(1, round(t_ * self.a.agents / 4))
        services = ["urgences", "medecine", "chirurgie", "pediatrie"]
        candidats = [p for p in self.cliniciens() if p.service in services and p.depart is None]
        for p in self.reserver(n_a06, candidats):
            jour = self.debut + timedelta(days=self.rng.randrange(self.a.jours))
            for _ in range(self.a.seuil + self.rng.randint(1, 15)):
                pseudo = self.patient_frais()
                self.ajouter_relation(Relation(pseudo, "", p.service, jour - timedelta(hours=2),
                                               jour + timedelta(days=1, hours=2)))
                t = self.instant(jour, jour + timedelta(days=1))
                self.ajouter_acces(Acces(t, p.id, p.compte, pseudo, "donnees_cliniques"))
                produits += 1
            self.jeu.attendu.append(("A06", p.id))
        return produits

    # -- sessions à privilèges --
    def sessions(self):
        n_normales = max(10, self.a.agents // 3)
        n = max(1, round(self.a.taux_anomalies * n_normales))
        comptes = {c.id: c for c in self.privilegies}

        def session(codes=()):
            c = self.rng.choice(self.privilegies)
            debut = self.instant(self.debut, self.reference - timedelta(hours=6))
            duree_max = self.rng.choice(DUREE_MAX_SESSIONS)
            approbateurs = [p for p in self.admins if p.id != c.proprietaire]
            s = Session(c.id, debut, self.rng.randint(5, duree_max), duree_max,
                        self.rng.choice(approbateurs).id, codes)
            self.jeu.sessions.append(s)
            return s

        for _ in range(n_normales):
            session()
        for _ in range(n):
            session(("B04",)).approbateur = ""
        for _ in range(n):
            s = session(("B05",))
            s.approbateur = comptes[s.compte].proprietaire
        for _ in range(n):
            s = session(("B06",))
            s.duree_min = s.duree_max + self.rng.randint(1, 180)

    def connexions(self):
        dernier = {}
        for a in self.jeu.acces:
            if a.compte not in dernier or a.t > dernier[a.compte]:
                dernier[a.compte] = a.t
        for c in self.jeu.comptes:
            if c.derniere_connexion is None:
                proprietaire = self.par_id.get(c.proprietaire)
                if proprietaire and proprietaire.depart and proprietaire.depart < self.reference:
                    c.derniere_connexion = dernier.get(c.id, proprietaire.depart - timedelta(hours=1))
                else:
                    c.derniere_connexion = dernier.get(
                        c.id, self.instant(self.reference - timedelta(days=7), self.reference))

    def generer(self) -> Jeu:
        self.personnes()
        self.patients()
        self.comptes_privilegies()
        self.anomalies_referentiel()
        n_episodes = max(50, self.a.acces // 4)
        self.episodes(n_episodes)
        anormaux = self.anomalies_acces()
        if anormaux >= self.a.acces:
            raise SystemExit("--acces trop petit pour le taux d'anomalies demandé")
        self.acces_normaux(self.a.acces - anormaux)
        self.sessions()
        self.connexions()
        # Identifiants dans l'ordre chronologique : rien ne distingue une anomalie par son numéro.
        self.jeu.acces.sort(key=lambda a: (a.t, a.personne, a.patient))
        for i, a in enumerate(self.jeu.acces, 1):
            a.id = f"A-{i:07d}"
        self.jeu.relations.sort(key=lambda r: (r.debut, r.patient))
        for i, r in enumerate(self.jeu.relations, 1):
            r.id = f"RS-{i:07d}"
        self.jeu.sessions.sort(key=lambda s: (s.debut, s.compte))
        for i, s in enumerate(self.jeu.sessions, 1):
            s.id = f"S-{i:05d}"
        return self.jeu


# --- Écriture --------------------------------------------------------------------------------

def ecrire(chemin: Path, entetes: list, lignes):
    chemin.parent.mkdir(parents=True, exist_ok=True)
    with chemin.open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter=";", lineterminator="\n")
        w.writerow(entetes)
        w.writerows(lignes)


def ecrire_jeu(jeu: Jeu, sortie: Path):
    ref = sortie / "referentiel"
    ecrire(ref / "services.csv", ["service_id", "libelle", "rattache_a"], [s[:3] for s in SERVICES])
    ecrire(ref / "categories.csv", ["categorie_id", "libelle", "niveau_sensibilite", "service_id"], CATEGORIES)
    ecrire(ref / "roles.csv", ["role_id", "libelle", "type"], ROLES)
    ecrire(ref / "roles_incompatibles.csv", ["role_a", "role_b"], ROLES_INCOMPATIBLES)
    ecrire(ref / "politiques.csv", ["politique_id", "type", "role_id", "categorie_id", "action", "libelle"],
           POLITIQUES)
    ecrire(ref / "systemes.csv", ["systeme_id", "libelle"], SYSTEMES)
    ecrire(sortie / "personnes.csv",
           ["personne_id", "nom", "service_id", "roles", "date_arrivee", "date_depart", "patient_pseudo"],
           ([p.id, p.nom, p.service, "|".join(p.roles), fmt(p.arrivee), fmt(p.depart) if p.depart else "",
             p.pseudo] for p in jeu.personnes))
    ecrire(sortie / "comptes.csv",
           ["compte_id", "login", "systeme_id", "proprietaire_id", "privilegie", "actif", "derniere_connexion"],
           ([c.id, c.login, c.systeme, c.proprietaire, str(c.privilegie).lower(), str(c.actif).lower(),
             fmt(c.derniere_connexion)] for c in jeu.comptes))
    ecrire(sortie / "patients.csv", ["patient_pseudo", "dossier_id"],
           ([p, f"DOS-{i:07d}"] for i, p in enumerate(jeu.patients, 1)))
    ecrire(sortie / "relations_soin.csv",
           ["relation_id", "patient_pseudo", "professionnel_id", "service_id", "debut", "fin"],
           ([r.id, r.patient, r.professionnel, r.service, fmt(r.debut), fmt(r.fin) if r.fin else ""]
            for r in jeu.relations))
    ecrire(sortie / "acces.csv",
           ["acces_id", "horodatage", "personne_id", "compte_id", "patient_pseudo", "categorie_id", "action",
            "contexte", "decision", "justification", "poste"],
           ([a.id, fmt(a.t), a.personne, a.compte, a.patient, a.categorie, a.action, a.contexte, a.decision,
             a.justification, a.poste] for a in jeu.acces))
    ecrire(sortie / "sessions_privilegiees.csv",
           ["session_id", "compte_id", "debut", "fin", "duree_max_min", "approbateur_id"],
           ([s.id, s.compte, fmt(s.debut), fmt(s.debut + timedelta(minutes=s.duree_min)), s.duree_max,
             s.approbateur] for s in jeu.sessions))
    attendu = list(jeu.attendu)
    attendu += [(c, a.id) for a in jeu.acces for c in a.codes]
    attendu += [(c, s.id) for s in jeu.sessions for c in s.codes]
    ecrire(sortie / "attendu.csv", ["code", "sujet_id"], sorted(attendu))
    return attendu


def analyser(arguments=None):
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--agents", type=int, default=1500)
    p.add_argument("--patients", type=int, default=60000)
    p.add_argument("--jours", type=int, default=30)
    p.add_argument("--acces", type=int, default=100000)
    p.add_argument("--graine", type=int, default=42)
    p.add_argument("--taux-anomalies", type=float, default=0.02)
    p.add_argument("--sortie", type=Path, required=True)
    p.add_argument("--reference", type=lire_instant, default=lire_instant("2026-12-01T00:00:00Z"),
                   help="date de référence des détections ; les accès couvrent les --jours précédents")
    p.add_argument("--seuil", type=int, default=50, help="seuil A06 (dossiers distincts par jour)")
    p.add_argument("--jours-inactivite", type=int, default=90, help="paramètre de B07")
    a = p.parse_args(arguments)
    if a.agents < 60 or a.patients < a.agents or a.acces < 1000:
        p.error("au moins 60 agents, autant de patients que d'agents et 1 000 accès")
    return a


def main(arguments=None) -> int:
    a = analyser(arguments)
    jeu = Generateur(a).generer()
    attendu = ecrire_jeu(jeu, a.sortie)
    (a.sortie / "generation.txt").write_text(
        f"python tools/generer_jeu_synthetique.py --agents {a.agents} --patients {a.patients} --jours {a.jours} "
        f"--acces {a.acces} --graine {a.graine} --taux-anomalies {a.taux_anomalies} "
        f"--reference {fmt(a.reference)} --seuil {a.seuil} --jours-inactivite {a.jours_inactivite}\n",
        encoding="utf-8")
    compte = {}
    for code, _ in attendu:
        compte[code] = compte.get(code, 0) + 1
    print(f"{len(jeu.personnes)} agents, {len(jeu.patients)} patients, {len(jeu.relations)} relations, "
          f"{len(jeu.acces)} accès, {len(jeu.sessions)} sessions, {len(jeu.comptes)} comptes -> {a.sortie}",
          file=sys.stderr)
    print("Anomalies attendues : " + ", ".join(f"{c} {n}" for c, n in sorted(compte.items())), file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
