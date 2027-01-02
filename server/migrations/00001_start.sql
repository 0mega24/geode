-- +goose Up
-- Each part of the server has a role that reads and writes its own tables only. The user of the server owns the tables.
-- +goose StatementBegin
DO $$
DECLARE part text;
BEGIN
  FOREACH part IN ARRAY ARRAY['geode_players', 'geode_owner', 'geode_jobs'] LOOP
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = part) THEN
      EXECUTE format('CREATE ROLE %I NOLOGIN', part);
      EXECUTE format('GRANT %I TO CURRENT_USER', part);
    END IF;
  END LOOP;
END
$$;
-- +goose StatementEnd

-- Who signed in. Only the hash of a token is kept, so this table opens nothing.
CREATE TABLE tokens (
  account uuid PRIMARY KEY,
  hash    bytea NOT NULL UNIQUE,
  until   timestamptz NOT NULL
);

-- The one key that signs the words of a sign-in. It is here so that a word is good at the next start of the server too.
CREATE TABLE login_key (
  one boolean PRIMARY KEY DEFAULT true CHECK (one),
  key bytea NOT NULL
);

-- Words that were used, until they are too old anyway.
CREATE TABLE login_words (
  word  text PRIMARY KEY,
  until timestamptz NOT NULL
);

-- The public half of the key of each PC that a player has used, with the signature that says whose it is.
CREATE TABLE player_pcs (
  account uuid NOT NULL,
  pc      text NOT NULL,
  card    json NOT NULL,
  seen_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (account, pc)
);

-- Goals of several players. A row goes when its goal ends, or when a member wants theirs removed. What is wanted and what
-- a member has are locked by the games, and nothing here can open them.
CREATE TABLE shared_goals (
  id         uuid PRIMARY KEY,
  maker      uuid NOT NULL,
  wanted     text NOT NULL,
  round      int NOT NULL DEFAULT 0,
  started_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE shared_goal_members (
  goal    uuid NOT NULL REFERENCES shared_goals (id) ON DELETE CASCADE,
  account uuid NOT NULL,
  state   text NOT NULL CHECK (state IN ('asked', 'invited', 'joined', 'left')),
  report  text,
  asked_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (goal, account)
);
CREATE INDEX shared_goal_members_account ON shared_goal_members (account);
-- The keys of a goal, locked for one PC each. All of one round are written anew when somebody has left.
CREATE TABLE shared_goal_rings (
  goal    uuid NOT NULL REFERENCES shared_goals (id) ON DELETE CASCADE,
  account uuid NOT NULL,
  pc      text NOT NULL,
  ring    text NOT NULL,
  PRIMARY KEY (goal, account, pc)
);

CREATE TABLE sessions (
  id         uuid PRIMARY KEY,
  profile    text NOT NULL,
  started_at timestamptz NOT NULL,
  seen_at    timestamptz NOT NULL,
  ended_at   timestamptz
);
CREATE INDEX sessions_seen ON sessions (seen_at DESC);

-- All that the mod sent, as it came. The tables below are counted from it once, when an event is new.
CREATE TABLE events (
  id         uuid PRIMARY KEY,
  at         timestamptz NOT NULL,
  profile    text NOT NULL,
  session_id uuid NOT NULL REFERENCES sessions (id),
  kind       text NOT NULL,
  data       jsonb NOT NULL
);
CREATE INDEX events_kind_at ON events (kind, at DESC);

-- what: item, coins, points or kill. item is the SkyBlock id, empty when the mod did not know it.
CREATE TABLE gains (
  session_id uuid NOT NULL REFERENCES sessions (id),
  hour       timestamptz NOT NULL,
  area       text NOT NULL,
  what       text NOT NULL,
  name       text NOT NULL,
  item       text NOT NULL,
  amount     double precision NOT NULL,
  PRIMARY KEY (session_id, hour, area, what, name, item)
);
CREATE INDEX gains_hour ON gains (hour);

-- One state event a minute, so this is the time spent in each area.
CREATE TABLE area_minutes (
  session_id uuid NOT NULL REFERENCES sessions (id),
  hour       timestamptz NOT NULL,
  area       text NOT NULL,
  minutes    integer NOT NULL,
  PRIMARY KEY (session_id, hour, area)
);

CREATE TABLE drops (
  id         uuid PRIMARY KEY,
  at         timestamptz NOT NULL,
  profile    text NOT NULL,
  area       text NOT NULL,
  name       text NOT NULL,
  rarity     text NOT NULL,
  magic_find integer
);
CREATE INDEX drops_at ON drops (at DESC);

-- The newest goals and stock of each profile, as the mod worked them out.
CREATE TABLE goals (
  profile text PRIMARY KEY,
  at      timestamptz NOT NULL,
  goals   jsonb NOT NULL
);
CREATE TABLE stock (
  profile text PRIMARY KEY,
  at      timestamptz NOT NULL,
  items   jsonb NOT NULL
);

CREATE TABLE suggestions (
  id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  created_at timestamptz NOT NULL DEFAULT now(),
  profile    text NOT NULL,
  item       text NOT NULL,
  amount     bigint NOT NULL CHECK (amount > 0),
  reason     text NOT NULL,
  state      text NOT NULL DEFAULT 'open' CHECK (state IN ('open', 'accepted', 'refused', 'applied'))
);

CREATE TABLE prices (
  item       text PRIMARY KEY,
  name       text NOT NULL DEFAULT '',
  buy        double precision,
  sell       double precision,
  bin        double precision,
  npc        double precision,
  updated_at timestamptz NOT NULL,
  gone_at    timestamptz
);
CREATE TABLE price_hours (
  item text NOT NULL,
  hour timestamptz NOT NULL,
  buy  double precision,
  sell double precision,
  bin  double precision,
  PRIMARY KEY (item, hour)
);
CREATE INDEX price_hours_hour ON price_hours (hour);

-- Only the owner's own part of the profile. The other members of a co-op are cut off before it gets here.
CREATE TABLE profile_latest (
  profile  text PRIMARY KEY,
  taken_at timestamptz NOT NULL,
  member   jsonb NOT NULL,
  museum   jsonb
);
CREATE TABLE progress (
  profile  text NOT NULL,
  name     text NOT NULL,
  taken_at timestamptz NOT NULL,
  value    double precision NOT NULL,
  PRIMARY KEY (profile, name, taken_at)
);

-- What Grafana reads. A view runs with the rights of its owner, so the reader needs no table.
CREATE VIEW v_sessions AS
SELECT s.id, s.profile, s.started_at, coalesce(s.ended_at, s.seen_at) AS ended_at,
       coalesce((SELECT sum(minutes) FROM area_minutes m WHERE m.session_id = s.id), 0)::integer AS minutes
FROM sessions s;

CREATE VIEW v_gains AS
SELECT g.hour, s.profile, g.session_id, g.area, g.what, g.name, g.item, g.amount,
       CASE WHEN g.what = 'coins' THEN g.amount
            WHEN g.what = 'item' THEN g.amount * coalesce(p.sell, p.npc, 0) END AS coins
FROM gains g
JOIN sessions s ON s.id = g.session_id
LEFT JOIN prices p ON p.item = g.item AND g.item <> '';

-- Every session of 5 minutes in an area has a rate for all that ever came there, also 0.
CREATE VIEW v_rates AS
WITH m AS (SELECT session_id, area, sum(minutes) AS minutes FROM area_minutes GROUP BY session_id, area),
  g AS (SELECT session_id, area, what, name, sum(amount) AS amount FROM gains GROUP BY session_id, area, what, name),
  k AS (SELECT DISTINCT s.profile, g.area, g.what, g.name FROM g JOIN sessions s ON s.id = g.session_id)
SELECT m.session_id, s.started_at, s.profile, m.area, k.what, k.name, coalesce(g.amount, 0) AS amount, m.minutes,
       coalesce(g.amount, 0) * 60 / m.minutes AS per_hour
FROM m
JOIN sessions s ON s.id = m.session_id
JOIN k ON k.profile = s.profile AND k.area = m.area
LEFT JOIN g ON g.session_id = m.session_id AND g.area = m.area AND g.what = k.what AND g.name = k.name
WHERE m.minutes >= 5;

CREATE VIEW v_state AS
SELECT at, profile, data->>'area' AS area, (data->>'purse')::double precision AS purse,
       (data->>'bits')::double precision AS bits
FROM events WHERE kind = 'state';

CREATE VIEW v_drops AS SELECT at, profile, area, name, rarity, magic_find FROM drops;
CREATE VIEW v_progress AS SELECT taken_at, profile, name, value FROM progress;
CREATE VIEW v_prices AS SELECT hour, item, buy, sell, bin FROM price_hours;

GRANT SELECT, INSERT, UPDATE, DELETE ON tokens, login_key, login_words, player_pcs, shared_goals, shared_goal_members,
  shared_goal_rings TO geode_players;
GRANT SELECT, INSERT, UPDATE, DELETE ON sessions, events, gains, area_minutes, drops, goals, stock, suggestions
  TO geode_owner;
GRANT SELECT ON prices, progress, v_gains, v_rates, v_state TO geode_owner;
GRANT SELECT, INSERT, UPDATE, DELETE ON prices, price_hours, profile_latest, progress TO geode_jobs;
GRANT SELECT, DELETE ON events TO geode_jobs;

-- The NixOS module makes this role before the server starts. Without it nobody but the server reads.
-- +goose StatementBegin
DO $$
BEGIN
  IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'geode_read') THEN
    GRANT SELECT ON v_sessions, v_gains, v_rates, v_state, v_drops, v_progress, v_prices TO geode_read;
  END IF;
END
$$;
-- +goose StatementEnd
