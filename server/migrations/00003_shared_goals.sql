-- +goose Up
-- Goals of several players. A row goes when its goal ends, or when a member wants theirs removed.
CREATE TABLE shared_goals (
  id         uuid PRIMARY KEY,
  maker      uuid NOT NULL,
  owned      boolean NOT NULL, -- counts what the members have now, else what they gained
  items      jsonb NOT NULL,
  started_at timestamptz NOT NULL DEFAULT now()
);

-- report: the last total of the member for each item of the goal, and nothing else that they own.
CREATE TABLE shared_goal_members (
  goal    uuid NOT NULL REFERENCES shared_goals (id) ON DELETE CASCADE,
  account uuid NOT NULL,
  state   text NOT NULL CHECK (state IN ('invited', 'joined', 'left')),
  report  jsonb NOT NULL DEFAULT '{}',
  PRIMARY KEY (goal, account)
);
CREATE INDEX shared_goal_members_account ON shared_goal_members (account);

-- +goose Down
DROP TABLE shared_goal_members, shared_goals;
