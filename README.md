# Atlas Bet — conseiller de paris sportifs (V1, mode DEMO/PAPER)

Surveille cotes et matchs (football, tennis, basketball), estime des probabilités à
partir de données **indépendantes des cotes**, signale les écarts sur Telegram, suit
les paris que **vous placez vous-même** et applique un plafond de pertes mensuelles.

**Aucun pari n'est jamais placé automatiquement.** Les modèles sont `UNVALIDATED` :
tant qu'aucune validation empirique n'existe, seules les données DEMO / SYNTHÉTIQUES
produisent des sélections. Une estimation peut se tromper ; aucun gain n'est promis.

## Démarrer la démo (aucune clé requise)

Prérequis : Docker, JDK 21 + Maven et Python 3.12 (sur ce poste, les outils voisins
`..\ATLAS-TRADING\.tools` sont détectés automatiquement).

```text
scripts\start-demo.ps1      # construit et démarre PostgreSQL, moteur FastAPI, backend
scripts\smoke.ps1           # scénario complet en 10 étapes, code de sortie non nul en cas d'échec
scripts\run-tests.ps1       # tests Python, moteur et backend (Testcontainers)
scripts\doctor.ps1          # diagnostic
```

API : http://127.0.0.1:18082/api/v1 — OpenAPI : `/v3/api-docs` (compte de démo
`admin` / `demo-admin-local`). En démo, Telegram passe par un émulateur
(`POST /admin/telegram/simulate`, `GET /admin/telegram/sent`).

## Observatoire web

http://127.0.0.1:18082/ avec la même authentification : Aujourd'hui, dossiers de match,
journal des engagements et laboratoire PAPER par compétition : Ligue 1, Premier League,
Bundesliga, La Liga, Champions League et Europa League. Six pilotes descriptifs `window-v1`
de 365 jours (entrée entre 60 et 50 minutes avant le match), sans promotion automatique ni
nouvelle alerte de mise ; anciens protocoles (`fr-pinnacle-v1`, `market-v2`) archivés.
Six mesures `spread-v1` chiffrent, sans seuil et sans pari test, l'écart entre la meilleure
cote française et le prix Pinnacle ([protocole](docs/protocol/spread-v1.md)).
Les clôtures manquantes et raisons d'abstention sont visibles. La collecte est ciblée
autour des matchs, plafonnée à 400 crédits réservés par mois.
Voir [le protocole, les limites et l'accès VPS](docs/OBSERVATORY.md).

## Passer en réel

Copier `.env.example` en `.env`, renseigner les secrets, puis `scripts\prepare-build.ps1`
et `docker compose up -d --build --wait`. Détails : [docs/RUNBOOK.md](docs/RUNBOOK.md).

- **Telegram** : `TELEGRAM_BOT_TOKEN` + `TELEGRAM_ALLOWED_CHAT_IDS` (chats privés autorisés).
  Commandes : /today, /sports, /analysis, /performance, /budget, /history, /paper,
  /pause, /resume, /help. Boutons : Voir analyse, J'ai parié (saisie guidée mise → cote
  → issue → bookmaker → confirmation), Ignorer, Mettre en pause.
  Le relais `/jackpot <instruction>` et les réponses aux messages `[Atlas Jackpot`
  déposent une demande textuelle dans une file persistante pour la session Claude Jackpot.
  Il n'exécute aucune instruction lui-même. Le traitement nécessite le PC et Claude
  actifs ; la file reste disponible lorsque le poste est éteint. Les commandes Bet
  sont conservées.
- **Cotes réelles** : `ODDS_PROVIDER=theoddsapi`, `THE_ODDS_API_KEY`, `SPORTS_ODDS_COMPETITIONS`.
- **Paris faits hors bot** : `POST /api/v1/manual-bets` avec `source: HORS_BOT`.

## Règles de risque

Plafond de 2 000 EUR de pertes par mois civil (Paris), mise unitaire ≤ 100 EUR,
exposition ≤ 500 EUR, perte quotidienne ≤ 250 EUR, pause d'au moins 24 h. Les gains ne
rechargent pas le budget. Le plafond ne voit que les paris déclarés. Configurez aussi
vos limites ANJ sur 7 jours chez chaque opérateur. Voir [docs/RISK_POLICY.md](docs/RISK_POLICY.md).

## Documentation

Le bot partagé route aussi les instructions par projet : `/jackpot`, `/trade`, `/bet`, `/studio`, `/immobilier`, `/land` suivis du message. `/atlas` affiche l’aide. Chaque projet possède une file durable isolée et sa propre session Claude (reprise des projets Atlas par Claude le 29/11/2026, auparavant Codex) ; aucune instruction n’est exécutée par le bot lui-même. Les commandes sportives existantes restent inchangées. La relève nécessite le PC et l’application Claude actifs ; sinon la file attend.

[Architecture](docs/ARCHITECTURE.md) · [Modèles](docs/MODEL_CARD.md) ·
[Fournisseurs](docs/DATA_PROVIDERS.md) · [Exploitation](docs/RUNBOOK.md) ·
[Tests](docs/TEST_REPORT.md) · [Livraison](docs/RELEASE_REPORT.md) ·
[Revue](docs/CLAUDE_CHALLENGE.md) · [Audit Atlas](docs/ATLAS_INFRA_AUDIT.md)

## Outils hors ligne (CLI Python)

`python -m atlas_bet demo | ingest-demo | scan | simulate | settle-demo | simulation-report`
(simulation DEMO en SQLite) et `evaluate | backtest <fichier.json>` (métriques sur un
historique horodaté, ex. `fixtures/sports/backtest_demo.json`). La CLI ne gère aucun
pari réel.

### Simulation « Si j’avais suivi Atlas Bet »

L’onglet **Simulation** compare une mise fixe et un pourcentage du capital sur les
alertes réelles livrées, les observations PAPER ou la démo, sans les mélanger.
Capital, période et compétition sont réglables. Bénéfice net, retours bruts,
exposition, rendement, baisse maximale et détail de chaque pari restent distincts.
Les mises sont hypothétiques et respectent les plafonds actuels ; les résultats
inconnus restent en attente. Aucun pari réel n’est placé.
