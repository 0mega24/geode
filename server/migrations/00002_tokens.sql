-- +goose Up
-- Who signed in. Only the hash of a token is kept, so this table opens nothing.
CREATE TABLE tokens (
  account uuid PRIMARY KEY,
  hash    bytea NOT NULL UNIQUE,
  until   timestamptz NOT NULL
);

-- +goose Down
DROP TABLE tokens;
