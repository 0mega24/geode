// Package login proves with Mojang's help which account a player has, and gives them a token of our own.
// The Minecraft token of the player never comes here.
package login

import (
	"cmp"
	"context"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"regexp"
	"slices"
	"strings"
	"time"

	"github.com/jackc/pgx/v5"
	"golang.org/x/time/rate"

	"github.com/0mega24/geode/server/internal/q"
)

const (
	wordLasts   = 30 * time.Second
	tokenLasts  = 30 * 24 * time.Hour
	asksAMinute = 300      // of Mojang, for all players together; only who may play gets this far
	mostAnswer  = 64 << 10 // bytes from Mojang; a profile with its skin has about 2 KB
)

// Mojang is the address that vanilla servers ask too.
const Mojang = "https://sessionserver.mojang.com"

var (
	// ErrNo has one text for all reasons, so nobody learns who is on the list.
	ErrNo = errors.New("not signed in")
	// ErrGone means that the game was signed in before, and that since then all of the account was deleted here. So a delete
	// on one PC ends the yes of the others too.
	ErrGone = errors.New("all about this account was deleted")
	// ErrSilent means that Mojang gave no answer, so nobody gets in.
	ErrSilent = errors.New("no answer from Mojang, try again later")

	name    = regexp.MustCompile(`^[A-Za-z0-9_]{1,16}$`)
	account = regexp.MustCompile(`^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$`)
)

// Check is what the mod sends after it told Mojang that it joins.
type Check struct {
	Name string `json:"name"`
	ID   string `json:"id"`
	Word string `json:"word"`
	// Again says that this PC was signed in before, so the player's yes may be older than a delete.
	Again bool `json:"again"`
}

type Token struct {
	Token string `json:"token"`
	Until int64  `json:"until"` // milliseconds since 1970
}

// Database is a pool.
type Database interface {
	q.DBTX
	Begin(ctx context.Context) (pgx.Tx, error)
}

type Service struct {
	Behind  string // the company that stands before this server and can read all, such as Cloudflare
	pool    Database
	db      *q.Queries
	address string
	mojang  string
	plays   func(account string) bool
	client  *http.Client
	key     []byte
	asks    *rate.Limiter
}

// Key signs the words. All servers on one database share it, so a sign-in goes on over a new start.
func Key(ctx context.Context, db *q.Queries) ([]byte, error) {
	if err := db.AddLoginKey(ctx, random(32)); err != nil {
		return nil, err
	}
	return db.LoginKey(ctx)
}

// New takes the address that players dial, from the settings: a Host header can be a lie.
func New(pool Database, key []byte, address, mojang string, plays func(account string) bool) *Service {
	return &Service{
		pool: pool, db: q.New(pool), address: address, mojang: mojang, plays: plays, key: key,
		asks: rate.NewLimiter(rate.Every(time.Minute/asksAMinute), asksAMinute),
		client: &http.Client{
			Timeout:       5 * time.Second,
			CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
		},
	}
}

// Everybody in place of a list of accounts opens the server to all.
const Everybody = "all"

// Plays says who may play: who is on the list, or everybody, and never who is banned.
func Plays(list, banned []string) func(account string) bool {
	return func(id string) bool {
		return account.MatchString(id) && !slices.Contains(banned, id) &&
			(slices.Contains(list, Everybody) || slices.Contains(list, id))
	}
}

func random(size int) []byte {
	out := make([]byte, size)
	_, _ = rand.Read(out)
	return out
}

// Word is signed and not remembered, so strangers who ask for many fill no memory.
func (s *Service) Word() string {
	body := binary.BigEndian.AppendUint64(random(16), uint64(time.Now().Add(wordLasts).UnixMilli()))
	return base64.RawURLEncoding.EncodeToString(append(body, s.sign(body)...))
}

func (s *Service) sign(body []byte) []byte {
	mac := hmac.New(sha256.New, s.key)
	mac.Write(body)
	return mac.Sum(nil)
}

// end says until when the word is good. Only a word that this key signed has one.
func (s *Service) end(word string) (time.Time, bool) {
	raw, err := base64.RawURLEncoding.Strict().DecodeString(word)
	// The decoder leaves line breaks out, and then the same word would count as a new one.
	isSame := base64.RawURLEncoding.EncodeToString(raw) == word
	if err != nil || !isSame || len(raw) != 16+8+sha256.Size || !hmac.Equal(raw[24:], s.sign(raw[:24])) {
		return time.Time{}, false
	}
	end := time.UnixMilli(int64(binary.BigEndian.Uint64(raw[16:24])))
	return end, time.Now().Before(end)
}

// use is true once for each word.
func (s *Service) use(ctx context.Context, word string, end time.Time) (bool, error) {
	if err := errors.Join(s.db.DropOldWords(ctx), s.db.DropOldTokens(ctx)); err != nil {
		return false, err
	}
	rows, err := s.db.UseWord(ctx, q.UseWordParams{Word: word, Until: end})
	return rows == 1, err
}

// SignIn asks Mojang only about accounts that may play, with a word of ours that nobody used before.
func (s *Service) SignIn(ctx context.Context, c Check) (Token, error) {
	end, good := s.end(c.Word)
	if !good || !name.MatchString(c.Name) || !s.plays(c.ID) {
		return Token{}, ErrNo
	}
	fresh, err := s.use(ctx, c.Word, end)
	if err != nil {
		return Token{}, err
	}
	if !fresh {
		return Token{}, ErrNo
	}
	// Only now, or one used word could eat the questions of everybody.
	if !s.asks.Allow() {
		return Token{}, ErrSilent
	}
	id, err := s.joined(ctx, c.Name, join(s.address, c.Word))
	if err != nil {
		return Token{}, err
	}
	if id != c.ID {
		return Token{}, ErrNo
	}
	token := base64.RawURLEncoding.EncodeToString(random(32))
	until := time.Now().Add(tokenLasts)
	err = pgx.BeginFunc(ctx, s.pool, func(tx pgx.Tx) error {
		db := q.New(tx)
		if err := db.LockAccount(ctx, id); err != nil {
			return err
		}
		if c.Again {
			if isKnown, err := db.IsKnown(ctx, id); err != nil || !isKnown {
				return cmp.Or(err, ErrGone)
			}
		}
		return db.SetToken(ctx, q.SetTokenParams{Account: id, Hash: s.hash(token), Until: until})
	})
	return Token{token, until.UnixMilli()}, err
}

// join is what the mod told Mojang. The address in it keeps another server from using the answer.
func join(address, word string) string {
	sum := sha256.Sum256([]byte("geode sign-in\n" + address + "\n" + word))
	return hex.EncodeToString(sum[:])[:40]
}

func (s *Service) joined(ctx context.Context, name, join string) (string, error) {
	ask := url.Values{"username": {name}, "serverId": {join}}
	r, err := http.NewRequestWithContext(ctx, http.MethodGet, s.mojang+"/session/minecraft/hasJoined?"+ask.Encode(), nil)
	if err != nil {
		return "", err
	}
	answer, err := s.client.Do(r)
	if err != nil {
		return "", fmt.Errorf("%w: %w", ErrSilent, err)
	}
	defer answer.Body.Close()
	switch answer.StatusCode {
	case http.StatusOK:
	case http.StatusNoContent, http.StatusForbidden:
		return "", ErrNo
	default:
		return "", fmt.Errorf("%w: status %d", ErrSilent, answer.StatusCode)
	}
	var profile struct{ ID string }
	if err := json.NewDecoder(io.LimitReader(answer.Body, mostAnswer)).Decode(&profile); err != nil {
		return "", fmt.Errorf("%w: %w", ErrSilent, err)
	}
	return withLines(profile.ID), nil
}

// withLines writes an id as the mod and Postgres do; Mojang leaves the lines out.
func withLines(id string) string {
	if len(id) != 32 {
		return ""
	}
	return strings.ToLower(id[:8] + "-" + id[8:12] + "-" + id[12:16] + "-" + id[16:20] + "-" + id[20:])
}

// A sign-in goes on for who plays, and only a new one names the company. So another company ends them all.
func (s *Service) hash(token string) []byte { return hash(s.Behind + token) }

func hash(token string) []byte {
	sum := sha256.Sum256([]byte(token))
	return sum[:]
}

// Account says whose token this is. Who is taken off the list is out at once, also with a good token.
func (s *Service) Account(ctx context.Context, token string) (string, error) {
	t, err := s.db.TokenAccount(ctx, s.hash(token))
	if errors.Is(err, pgx.ErrNoRows) || err == nil && !s.plays(t.Account) {
		return "", ErrNo
	}
	if err != nil {
		return "", err
	}
	// A line asks this every 20 seconds, so the sign-in goes on for who plays. Once a day is enough to write it.
	if until := time.Now().Add(tokenLasts); until.Sub(t.Until) > 24*time.Hour {
		err = s.db.KeepToken(ctx, q.KeepTokenParams{Hash: s.hash(token), Until: until})
	}
	return t.Account, err
}

// SignOut takes the token of the account back.
func (s *Service) SignOut(ctx context.Context, account string) error {
	return s.db.EndToken(ctx, account)
}
