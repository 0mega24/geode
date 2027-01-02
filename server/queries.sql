-- name: SeeSession :exec
INSERT INTO sessions (id, profile, started_at, seen_at)
VALUES (@id::text::uuid, @profile, @at, @at)
ON CONFLICT (id) DO UPDATE SET
  started_at = least(sessions.started_at, excluded.started_at),
  seen_at = greatest(sessions.seen_at, excluded.seen_at);

-- name: EndSession :exec
UPDATE sessions SET ended_at = @at::timestamptz WHERE id = @id::text::uuid;

-- name: AddEvent :execrows
INSERT INTO events (id, at, profile, session_id, kind, data)
VALUES (@id::text::uuid, @at, @profile, @session::text::uuid, @kind, @data)
ON CONFLICT (id) DO NOTHING;

-- name: AddGain :exec
INSERT INTO gains (session_id, hour, area, what, name, item, amount)
VALUES (@session::text::uuid, date_trunc('hour', @at::timestamptz), @area, @what, @name, @item, @amount)
ON CONFLICT (session_id, hour, area, what, name, item) DO UPDATE SET amount = gains.amount + excluded.amount;

-- name: AddMinute :exec
INSERT INTO area_minutes (session_id, hour, area, minutes)
VALUES (@session::text::uuid, date_trunc('hour', @at::timestamptz), @area, 1)
ON CONFLICT (session_id, hour, area) DO UPDATE SET minutes = area_minutes.minutes + 1;

-- name: AddDrop :exec
INSERT INTO drops (id, at, profile, area, name, rarity, magic_find)
VALUES (@id::text::uuid, @at, @profile, @area, @name, @rarity, @magic_find);

-- name: DropOldEvents :exec
-- Stock and goals are large and only the newest counts, which has a table of its own.
DELETE FROM events
WHERE at < now() - interval '90 days' OR (kind IN ('stock', 'goals') AND at < now() - interval '2 days');

-- name: SetGoals :exec
INSERT INTO goals (profile, at, goals) VALUES (@profile, @at, @goals)
ON CONFLICT (profile) DO UPDATE SET at = excluded.at, goals = excluded.goals WHERE goals.at <= excluded.at;

-- name: SetStock :exec
INSERT INTO stock (profile, at, items) VALUES (@profile, @at, @items)
ON CONFLICT (profile) DO UPDATE SET at = excluded.at, items = excluded.items WHERE stock.at <= excluded.at;

-- name: Goals :many
SELECT profile, at, goals FROM goals ORDER BY at DESC;

-- name: Stock :many
SELECT profile, at, items FROM stock ORDER BY at DESC;

-- name: Days :many
SELECT date_trunc('day', g.hour)::timestamptz AS day, g.profile, coalesce(sum(g.coins), 0)::double precision AS coins,
       coalesce(sum(g.amount) FILTER (WHERE g.what = 'kill'), 0)::double precision AS kills
FROM v_gains g WHERE g.hour > now() - interval '30 days'
GROUP BY 1, 2 ORDER BY 1;

-- name: Progress :many
SELECT profile, name, min(value)::double precision AS low, max(value)::double precision AS high
FROM progress WHERE taken_at > now() - interval '30 days'
GROUP BY profile, name ORDER BY name;

-- name: Patterns :many
SELECT profile, what, name, area, count(*)::integer AS sessions,
       percentile_cont(0.5) WITHIN GROUP (ORDER BY per_hour)::double precision AS median,
       min(per_hour)::double precision AS low, max(per_hour)::double precision AS high
FROM v_rates WHERE started_at > now() - interval '90 days'
GROUP BY profile, what, name, area
HAVING max(per_hour) > 0
ORDER BY count(*) DESC, name, median DESC LIMIT 200;

-- name: Suggestions :many
SELECT id, created_at, profile, item, amount, reason, state FROM suggestions
WHERE state IN ('open', 'accepted') ORDER BY id;

-- name: Suggest :one
INSERT INTO suggestions (profile, item, amount, reason) VALUES (@profile, @item, @amount, @reason) RETURNING id;

-- name: Answer :execrows
UPDATE suggestions SET state = @state WHERE id = @id AND state = 'open';

-- name: Accepted :many
SELECT id, item, amount FROM suggestions WHERE state = 'accepted' AND profile = @profile ORDER BY id;

-- name: Applied :exec
UPDATE suggestions SET state = 'applied' WHERE id = @id AND state = 'accepted';

-- name: SetBazaar :exec
-- A 0 is a side without any offer.
INSERT INTO prices (item, buy, sell, updated_at)
SELECT item, nullif(buy, 0), nullif(sell, 0), now()
FROM (SELECT unnest(@items::text[]) AS item, unnest(@buys::double precision[]) AS buy,
  unnest(@sells::double precision[]) AS sell) AS t
ON CONFLICT (item) DO UPDATE SET buy = excluded.buy, sell = excluded.sell, updated_at = now(), gone_at = NULL
WHERE (prices.buy, prices.sell, prices.gone_at) IS DISTINCT FROM (excluded.buy, excluded.sell, NULL);

-- name: MarkGone :exec
-- The old price stays, with the time since when nobody offers the item.
UPDATE prices SET gone_at = now()
WHERE gone_at IS NULL AND (buy IS NOT NULL OR sell IS NOT NULL) AND NOT item = ANY (@items::text[]);

-- name: SetBins :exec
INSERT INTO prices (item, bin, updated_at)
SELECT item, bin, now()
FROM (SELECT unnest(@items::text[]) AS item, unnest(@bins::double precision[]) AS bin) AS t
ON CONFLICT (item) DO UPDATE SET bin = excluded.bin, updated_at = now()
WHERE prices.bin IS DISTINCT FROM excluded.bin;

-- name: ClearBins :exec
UPDATE prices SET bin = NULL WHERE bin IS NOT NULL AND NOT item = ANY (@items::text[]);

-- name: SetItems :exec
INSERT INTO prices (item, name, npc, updated_at)
SELECT item, name, nullif(npc, 0), now()
FROM (SELECT unnest(@items::text[]) AS item, unnest(@names::text[]) AS name,
  unnest(@npcs::double precision[]) AS npc) AS t
ON CONFLICT (item) DO UPDATE SET name = excluded.name, npc = excluded.npc
WHERE (prices.name, prices.npc) IS DISTINCT FROM (excluded.name, excluded.npc);

-- name: KeepHour :exec
INSERT INTO price_hours (item, hour, buy, sell, bin)
SELECT item, date_trunc('hour', now()), CASE WHEN gone_at IS NULL THEN buy END,
  CASE WHEN gone_at IS NULL THEN sell END, bin
FROM prices WHERE bin IS NOT NULL OR (gone_at IS NULL AND (buy IS NOT NULL OR sell IS NOT NULL))
ON CONFLICT (item, hour) DO UPDATE SET buy = excluded.buy, sell = excluded.sell, bin = excluded.bin
WHERE (price_hours.buy, price_hours.sell, price_hours.bin) IS DISTINCT FROM (excluded.buy, excluded.sell, excluded.bin);

-- name: DropOldHours :exec
DELETE FROM price_hours WHERE hour < now() - interval '180 days';

-- name: ThinHours :exec
-- The point of a day is its first hour that has one.
DELETE FROM price_hours p
WHERE p.hour < date_trunc('day', now() - interval '14 days') AND EXISTS (
  SELECT FROM price_hours f WHERE f.item = p.item AND f.hour < p.hour AND f.hour >= date_trunc('day', p.hour));

-- name: Prices :many
SELECT item, buy, sell, bin, npc, gone_at FROM prices ORDER BY item;

-- name: SetProfile :exec
INSERT INTO profile_latest (profile, taken_at, member, museum) VALUES (@profile, @taken_at, @member, @museum)
ON CONFLICT (profile) DO UPDATE SET taken_at = excluded.taken_at, member = excluded.member,
  museum = coalesce(excluded.museum, profile_latest.museum);

-- name: AddProgress :exec
INSERT INTO progress (profile, name, taken_at, value)
SELECT @profile, name, @taken_at, value
FROM (SELECT unnest(@names::text[]) AS name, unnest(@values::double precision[]) AS value) AS t
ON CONFLICT DO NOTHING;

-- name: LastPull :one
SELECT coalesce(max(taken_at), 'epoch')::timestamptz AS at FROM profile_latest;

-- name: IsOn :one
SELECT EXISTS (SELECT FROM sessions WHERE seen_at > now() - interval '3 minutes' AND ended_at IS NULL) AS on;

-- name: LastState :many
SELECT DISTINCT ON (profile) profile, at, area, coalesce(purse, 0)::double precision AS purse,
       coalesce(bits, 0)::double precision AS bits
FROM v_state WHERE at > now() - interval '1 day' ORDER BY profile, at DESC;

-- name: LiveRates :many
SELECT profile, (data->>'what')::text AS what, (data->>'name')::text AS name, (data->>'area')::text AS area,
       (sum((data->>'count')::double precision) * 4)::double precision AS per_hour
FROM events WHERE kind = 'gain' AND at > now() - interval '15 minutes'
GROUP BY 1, 2, 3, 4 ORDER BY per_hour DESC LIMIT 100;

-- name: LastProgress :many
SELECT DISTINCT ON (profile, name) profile, name, value FROM progress ORDER BY profile, name, taken_at DESC;

-- name: SetToken :exec
-- One token for each account: a new sign-in ends the old one.
INSERT INTO tokens (account, hash, until) VALUES (@account::text::uuid, @hash, @until)
ON CONFLICT (account) DO UPDATE SET hash = excluded.hash, until = excluded.until;

-- name: TokenAccount :one
SELECT account::text AS account, until FROM tokens WHERE hash = @hash AND until > now();

-- name: KeepToken :exec
UPDATE tokens SET until = @until WHERE hash = @hash;

-- name: LockAccount :exec
-- A delete and a sign-in of one account go one after the other, or the sign-in could bring a deleted account back.
SELECT pg_advisory_xact_lock(hashtextextended(@account::text, 0));

-- name: EndToken :exec
DELETE FROM tokens WHERE account = @account::text::uuid;

-- name: DropOldTokens :exec
DELETE FROM tokens WHERE until < now();

-- name: IsKnown :one
-- What others say of the account does not count: somebody may ask it to join a goal at any time.
SELECT (EXISTS (SELECT FROM tokens t WHERE t.account = @account::text::uuid)
  OR EXISTS (SELECT FROM player_pcs p WHERE p.account = @account::text::uuid)
  OR EXISTS (SELECT FROM shared_goal_members m WHERE m.account = @account::text::uuid AND m.state <> 'asked'))::bool;

-- name: AddLoginKey :exec
INSERT INTO login_key (key) VALUES (@key) ON CONFLICT DO NOTHING;

-- name: LoginKey :one
SELECT key FROM login_key;

-- name: UseWord :execrows
INSERT INTO login_words (word, until) VALUES (@word, @until) ON CONFLICT DO NOTHING;

-- name: DropOldWords :exec
DELETE FROM login_words WHERE until < now();

-- name: SharedGoals :many
SELECT goal::text FROM shared_goal_members WHERE account = @account::text::uuid ORDER BY goal;

-- name: KnownSharedGoals :many
-- Without those that somebody asks for and the game has not taken: who asks hears nothing of the one they ask.
SELECT goal::text FROM shared_goal_members WHERE account = @account::text::uuid AND state <> 'asked' ORDER BY goal;

-- name: DropOldestAsked :exec
DELETE FROM shared_goal_members m WHERE m.account = @account::text::uuid AND m.state = 'asked' AND m.goal NOT IN (
  SELECT n.goal FROM shared_goal_members n WHERE n.account = @account::text::uuid AND n.state = 'asked'
  ORDER BY n.asked_at DESC, n.goal LIMIT @most::int
);

-- name: SharedGoal :one
SELECT id::text AS id, maker::text AS maker, wanted, round, started_at FROM shared_goals WHERE id = @id::text::uuid;

-- name: LockSharedGoal :one
SELECT maker::text FROM shared_goals WHERE id = @id::text::uuid FOR UPDATE;

-- name: SharedGoalMembers :many
SELECT account::text AS account, state, report FROM shared_goal_members
WHERE goal = @goal::text::uuid ORDER BY account;

-- name: CountJoinedGoals :one
SELECT count(*) FROM shared_goal_members WHERE account = @account::text::uuid AND state = 'joined';

-- name: SetSharedGoal :execrows
-- Only its maker changes a goal.
INSERT INTO shared_goals (id, maker, wanted) VALUES (@id::text::uuid, @maker::text::uuid, @wanted)
ON CONFLICT (id) DO UPDATE SET wanted = excluded.wanted WHERE shared_goals.maker = excluded.maker;

-- name: AddSharedGoalMember :exec
INSERT INTO shared_goal_members (goal, account, state) VALUES (@goal::text::uuid, @account::text::uuid, @state)
ON CONFLICT DO NOTHING;

-- name: SetSharedGoalState :exec
UPDATE shared_goal_members SET state = @state WHERE goal = @goal::text::uuid AND account = @account::text::uuid;

-- name: SetSharedGoalReport :exec
UPDATE shared_goal_members SET report = @report WHERE goal = @goal::text::uuid AND account = @account::text::uuid;

-- name: ForgetSharedGoalMember :exec
DELETE FROM shared_goal_members WHERE goal = @goal::text::uuid AND account = @account::text::uuid;

-- name: EndSharedGoal :exec
DELETE FROM shared_goals WHERE id = @id::text::uuid;

-- name: SetPlayerPC :exec
-- Minecraft has a new chat key every day or two, and each card with it says the same. A new one would tell all members of
-- the goals that the player is there. Once in 30 days it is taken, or all cards would end with the key of Mojang that signed
-- them.
INSERT INTO player_pcs (account, pc, card) VALUES (@account::text::uuid, @pc, @card)
ON CONFLICT (account, pc) DO UPDATE SET seen_at = now(), card = CASE
  WHEN player_pcs.card::jsonb ->> 'signs' = excluded.card::jsonb ->> 'signs'
    AND (excluded.card::jsonb ->> 'until')::numeric - (player_pcs.card::jsonb ->> 'until')::numeric < 30 * 86400000::numeric
  THEN player_pcs.card ELSE excluded.card
END;

-- name: KeepPlayerPCs :exec
DELETE FROM player_pcs p WHERE p.account = @account::text::uuid AND p.pc NOT IN (
  SELECT n.pc FROM player_pcs n WHERE n.account = @account::text::uuid ORDER BY n.seen_at DESC LIMIT @most::int
);

-- name: DropPlayerPCs :exec
DELETE FROM player_pcs WHERE account = @account::text::uuid;

-- name: ForgetSharedGoalRings :exec
-- A ring of nobody stays in its place, so the next member who plays sees that somebody left and makes new keys.
UPDATE shared_goal_rings SET account = '00000000-0000-0000-0000-000000000000', pc = gen_random_uuid()::text, ring = ''
WHERE account = @account::text::uuid;

-- name: OwnData :one
-- All that is kept of a player. Each new table with an account in it belongs here, and in Forget.
SELECT json_build_object(
  'account', @account::text,
  'signedInUntil', (SELECT until FROM tokens t WHERE t.account = @account::text::uuid),
  'pcs', (
    SELECT coalesce(json_agg(json_build_object('card', p.card, 'seenAt', p.seen_at) ORDER BY p.seen_at), '[]')
    FROM player_pcs p WHERE p.account = @account::text::uuid
  ),
  'goals', (
    SELECT coalesce(json_agg(json_build_object(
      'id', g.id, 'isMine', g.maker = m.account, 'startedAt', g.started_at, 'wanted', g.wanted, 'state', m.state,
      'report', m.report,
      'rings', (SELECT coalesce(json_agg(r.ring), '[]') FROM shared_goal_rings r WHERE r.goal = g.id AND r.account = m.account)
    ) ORDER BY g.started_at), '[]')
    FROM shared_goal_members m JOIN shared_goals g ON g.id = m.goal WHERE m.account = @account::text::uuid
  )
)::json AS data;

-- name: SharedGoalPCs :many
SELECT p.account::text AS account, p.card FROM player_pcs p
JOIN shared_goal_members m ON m.account = p.account
WHERE m.goal = @goal::text::uuid AND m.state <> 'asked' ORDER BY p.account, p.pc;

-- name: SharedGoalRings :many
SELECT account::text AS account, pc, ring FROM shared_goal_rings WHERE goal = @goal::text::uuid ORDER BY account, pc;

-- name: NextSharedGoalRound :execrows
UPDATE shared_goals SET round = @round WHERE id = @id::text::uuid AND round = @round - 1;

-- name: SharedGoalRound :one
SELECT round FROM shared_goals WHERE id = @id::text::uuid;

-- name: DropSharedGoalRings :exec
DELETE FROM shared_goal_rings WHERE goal = @goal::text::uuid;

-- name: AddSharedGoalRing :exec
-- Only for a PC of somebody who is in the goal, and the first one stays.
INSERT INTO shared_goal_rings (goal, account, pc, ring)
SELECT m.goal, m.account, p.pc, @ring FROM shared_goal_members m JOIN player_pcs p ON p.account = m.account
WHERE m.goal = @goal::text::uuid AND m.account = @account::text::uuid AND m.state IN ('invited', 'joined') AND p.pc = @pc
ON CONFLICT DO NOTHING;
