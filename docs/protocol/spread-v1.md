# Mesure d'écart spread-v1 — 1er décembre 2026

## Pourquoi

Diagnostic du 1er décembre 2026 sur les pilotes `window-v1` (du 24/11 au 1/12, base de
production, lecture seule) : 66 matchs suivis, 63 avec des cotes fraîches et synchronisées
mais aucun écart d'au moins 3 %, 2 observations enregistrées, 1 référence Pinnacle absente.
Sur ces 63 matchs, la meilleure cote française était en moyenne 4,2 % sous le prix Pinnacle
sans marge ; meilleur écart +1,06 %. À ce rythme, aucun pilote n'atteint 150 observations
en 365 jours. La collecte n'est pas en cause : c'est le seuil qui n'est presque jamais atteint.

`spread-v1` mesure cet écart pour chaque match, sans seuil, afin de le chiffrer proprement.
Ce n'est pas une stratégie et cela ne cherche pas à en trouver une.

## Règles (figées à la migration V12)

- Six expériences `spread-v1:<compétition>`, 365 jours, mêmes six compétitions.
- Mêmes conditions d'entrée que `window-v1` : coup d'envoi dans plus de 50 et au plus
  60 minutes, cotes collectées après H−60, référence Pinnacle complète à trois issues,
  retrait proportionnel de la marge, fraîcheur 15 minutes, décalage de mise à jour de
  5 minutes maximum, pas de rattrapage après H−50.
- Aucun seuil : on retient l'issue et le bookmaker français au meilleur écart
  (cote × probabilité Pinnacle − 1), positif ou négatif. Départage : bookmaker puis issue.
- Une mesure par match et par expérience, plus le meilleur écart de chaque bookmaker admissible.
- Clôture : un seul contrôle après le coup d'envoi, avec la référence Pinnacle relevée dans
  les 15 minutes précédentes. Sans référence fraîche, la clôture est marquée manquante ;
  aucune cote plus ancienne ne la remplace.

## Ce que ce n'est pas

- Pas un pari test : les mesures sont dans la table `spread_measurement`, jamais dans
  `research_observation`. Elles n'apparaissent ni dans Telegram, ni dans `/paper`, ni dans
  la simulation, ni dans les résultats en attente.
- Pas de ROI ni de résultat de match : seuls des écarts de cotes sont enregistrés.
- Aucun crédit supplémentaire : la mesure réutilise les relevés des fenêtres existantes.
- Les pilotes `window-v1` et les archives ne sont pas modifiés.

## Règle de revue, fixée avant les données

Sur les six compétitions réunies, à 400 matchs mesurés ou 56 jours après le début (le premier
atteint) :

- moins de 2 % des matchs avec un écart ≥ 3 % : piste « cotes françaises contre Pinnacle »
  déclarée close ;
- sinon : examiner où les écarts se concentrent (compétition, bookmaker) avant tout nouveau
  protocole.

Le statut est recalculé à chaque consultation ; il n'est pas gelé à l'échéance. Ces seuils
(400, 56 jours, 3 %, 2 %) sont des choix de conception, pas des seuils statistiques.

## Limites

- Les sept premiers jours de `window-v1` laissent attendre la conclusion « piste close ».
- Un écart positif n'est pas une preuve de valeur : le prix Pinnacle démargé est une
  référence imparfaite et le retrait proportionnel surestime les issues improbables.
- La cote relevée n'est pas garantie accessible sur le compte de l'utilisateur.
- Fenêtres manquées (quota, interruption) : le tableau n'est pas exhaustif.
