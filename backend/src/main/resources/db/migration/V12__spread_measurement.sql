-- Cohorte descriptive spread-v1 : écart de la meilleure cote FR au prix Pinnacle démargé,
-- sans seuil, une mesure par match. Table distincte : ce ne sont ni des observations ni des
-- paris test, et rien n'en sort vers Telegram, la simulation ou /paper.
INSERT INTO research_experiment(id,ends_at,competition,parameters)
SELECT 'spread-v1:'||competition, now()+interval '365 days', competition,
 (parameters - 'threshold' - 'min_events' - 'min_coverage')
 || '{"selection":"best FR edge per match between H-60 and H-50; no threshold","decision":"measurement only; pooled review rule fixed before data","measure_only":true,"descriptive_only":true,"review_events":400,"review_days":56,"review_edge":0.03,"review_share":0.02}'::jsonb
FROM research_experiment WHERE id LIKE 'window-v1:%';

CREATE TABLE spread_measurement (
 experiment_id text NOT NULL REFERENCES research_experiment,
 event_id text NOT NULL REFERENCES event,
 bookmaker text NOT NULL, outcome text NOT NULL, price numeric NOT NULL CHECK(price>1),
 fair_probability numeric NOT NULL CHECK(fair_probability>0 AND fair_probability<1),
 edge numeric NOT NULL,
 by_bookmaker jsonb NOT NULL,          -- meilleur écart de chaque bookmaker FR admissible
 created_at timestamptz NOT NULL DEFAULT now(),
 starts_at_capture timestamptz NOT NULL,
 closed_at timestamptz,                -- contrôle de clôture effectué (une seule fois)
 close_edge numeric,                   -- cote prise × p Pinnacle de clôture − 1 ; NULL = clôture manquante
 PRIMARY KEY(experiment_id,event_id)
);
