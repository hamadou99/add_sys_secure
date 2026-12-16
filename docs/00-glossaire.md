# 00 — Glossaire

| Terme | Définition dans Sentinelle |
|---|---|
| **Accès** (`hao:DemandeAcces`) | Un événement du journal : une personne, avec un compte, a tenté une action sur une donnée d'un dossier, à un instant, dans un contexte, avec une décision. |
| **Alerte** | Résultat d'une détection sur un sujet (un accès, un compte, une personne, une session). Porte une gravité, une explication et un statut dans le circuit de revue. |
| **Attribuable** | On sait quelle personne physique a réalisé l'accès (compte nominatif, propriétaire identifié). |
| **Break-glass** | Accès d'urgence qui contourne les règles normales ; légitime s'il est justifié et revu après coup. |
| **Catégorie de données** | Classe de contenu d'un dossier (administratif, clinique, psychiatrique, VIH, génétique…) avec un niveau de sensibilité de 1 à 3. |
| **Consultation** | Requête de lecture exposée par l'API (équipe de soin, piste d'audit d'un dossier, statistiques). Ne crée pas d'alerte. |
| **Détection** | Requête SPARQL du catalogue (`ontology/detections/`) qui produit des sujets d'alerte. Code A01–A08 (accès) ou B01–B07 (IAM/PAM). |
| **DPI** | Dossier patient informatisé. |
| **DPO / délégué** | Délégué à la protection des données : traite les alertes du volet A. |
| **Établissement** | Locataire de la plateforme (hôpital, clinique, banque). Ses données sont isolées. |
| **Format pivot** | Jeu de fichiers CSV normalisés (`docs/04`) dans lequel toute source est d'abord convertie. |
| **Jeu doré** | Jeu de données dont les résultats attendus sont connus et vérifiés automatiquement. |
| **Justifié** | Un motif légitime existe : relation de soin valide, ou justification écrite d'urgence acceptée en revue. |
| **Lot d'ingestion** | Un fichier reçu d'une source, traité en une fois, avec son rapport de qualité. |
| **Oracle** | `tools/verifier_reference.py` : implémentation de référence en Python des résultats attendus. |
| **PAM** | Gestion des accès à privilèges : comptes administrateurs, sessions approuvées, durée limitée, principe des quatre yeux. |
| **Pseudonyme patient** | Identifiant `HX-…` calculé chez l'établissement (HMAC) ; Sentinelle ne voit jamais l'identité du patient. |
| **Relation de soin** | Lien daté entre un patient et un professionnel (individuelle) ou un service (collective : venue, séjour). |
| **SoD** | Séparation des tâches : rôles qu'une même personne ne doit pas cumuler (matrice `hao:incompatibleAvec`). |
| **TBox / ABox** | Schéma de l'ontologie / faits (données). |
| **Vérifiable** | Un tiers peut reconstituer qui a fait quoi, quand, et pourquoi, à partir de traces complètes et intègres. |
