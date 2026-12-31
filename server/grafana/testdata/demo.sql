-- 30 days of made-up play of a made-up profile, for the dashboards. Nothing here is from a real game.
SELECT setseed(0.42);

-- One session a day of two hours, in turn in three places; the last one runs now.
INSERT INTO sessions (id, profile, started_at, seen_at, ended_at)
SELECT ('00000000-0000-4000-9000-' || lpad(d::text, 12, '0'))::uuid, 'Apple',
  now() - make_interval(days => d, hours => 2), now() - make_interval(days => d),
  CASE WHEN d > 0 THEN now() - make_interval(days => d) END
FROM generate_series(0, 29) d;

CREATE TEMP TABLE played AS
SELECT id AS session_id, date_trunc('hour', started_at) AS hour, started_at,
  (ARRAY['Barn', 'Deep Caverns', 'Spider Den'])[1 + extract(day FROM started_at)::int % 3] AS area
FROM sessions;

INSERT INTO area_minutes SELECT session_id, hour, area, 100 + (random() * 20)::int FROM played;

INSERT INTO gains (session_id, hour, area, what, name, item, amount)
SELECT p.session_id, p.hour, p.area, g.what, g.name, g.item, round(g.usual * (0.6 + random() * 0.8))
FROM played p
JOIN (VALUES
  ('Barn', 'item', 'Leather', 'LEATHER', 900), ('Barn', 'item', 'Raw Beef', 'RAW_BEEF', 700),
  ('Barn', 'kill', 'Cow', '', 400), ('Barn', 'points', 'Farming XP', '', 30000),
  ('Deep Caverns', 'item', 'Diamond', 'DIAMOND', 1200), ('Deep Caverns', 'points', 'Mining XP', '', 45000),
  ('Deep Caverns', 'kill', 'Lapis Zombie', '', 150),
  ('Spider Den', 'item', 'String', 'STRING', 1500), ('Spider Den', 'kill', 'Spider', '', 600),
  ('Spider Den', 'points', 'Combat XP', '', 25000), ('Spider Den', 'coins', 'Coins', '', 40000)
) AS g (area, what, name, item, usual) ON g.area = p.area;

INSERT INTO events (id, at, profile, session_id, kind, data)
SELECT gen_random_uuid(), p.started_at + make_interval(mins => m * 10), 'Apple', p.session_id, 'state',
  jsonb_build_object('area', p.area, 'bits', 4000 + p.n * 40,
    'purse', 1000000 + p.n * 90000 + m * 8000 + (random() * 50000)::int)
FROM (SELECT *, row_number() OVER (ORDER BY started_at) AS n FROM played) p, generate_series(0, 11) m;

-- The last quarter of an hour, for the live rates.
INSERT INTO events (id, at, profile, session_id, kind, data)
SELECT gen_random_uuid(), now() - make_interval(mins => m), 'Apple', '00000000-0000-4000-9000-000000000000', 'gain',
  jsonb_build_object('what', g.what, 'name', g.name, 'area', 'Barn', 'count', g.count)
FROM generate_series(1, 14) m,
  (VALUES ('item', 'Leather', 8), ('item', 'Raw Beef', 6), ('kill', 'Cow', 4), ('points', 'Farming XP', 300))
    AS g (what, name, count);

WITH d AS (
  SELECT gen_random_uuid() AS id, p.started_at + random() * interval '100 minutes' AS at, p.session_id, p.area,
    (ARRAY['RARE', 'RARE', 'RARE', 'VERY RARE', 'CRAZY RARE'])[1 + floor(random() * 5)::int] AS rarity
  FROM played p, generate_series(1, 2) n WHERE random() < 0.6 AND p.started_at < now() - interval '1 day'
), e AS (
  INSERT INTO events (id, at, profile, session_id, kind, data) SELECT id, at, 'Apple', session_id, 'drop', '{}' FROM d
)
INSERT INTO drops SELECT id, at, 'Apple', area, 'Enchanted Book', rarity, 180 + (random() * 60)::int FROM d;

INSERT INTO prices (item, buy, sell, bin, npc, updated_at)
VALUES ('LEATHER', 6, 5, NULL, 3, now()), ('RAW_BEEF', 5, 4, NULL, 4, now()), ('DIAMOND', 9, 8, NULL, 8, now()),
  ('STRING', 7, 6, NULL, 3, now());
INSERT INTO price_hours (item, hour, buy, sell)
SELECT item, date_trunc('hour', now()) - make_interval(hours => h), buy * (0.9 + random() * 0.2),
  sell * (0.9 + random() * 0.2)
FROM prices, generate_series(0, 719, 6) h;

INSERT INTO progress (profile, name, taken_at, value)
SELECT 'Apple', g.name, now() - make_interval(days => d), g.first + (29 - d) * g.daily
FROM generate_series(0, 29) d,
  (VALUES ('skyblock level', 8200, 35), ('bank', 5000000, 250000), ('purse', 1000000, 90000),
    ('skill/farming', 900000, 30000), ('skill/mining', 1500000, 45000), ('skill/combat', 700000, 25000),
    ('slayer/spider', 12000, 500), ('slayer/zombie', 30000, 200), ('tree/mining', 200000, 9000),
    ('collection/LEATHER', 5000, 900), ('collection/DIAMOND', 20000, 1200)) AS g (name, first, daily);
