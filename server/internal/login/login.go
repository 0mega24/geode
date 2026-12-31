// Package login proves with Mojang's help which account a player has, and gives them a token of our own.
// The Minecraft token of the player never comes here.
package login

import (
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
	"strings"
	"sync"
	"time"

	"github.com/jackc/pgx/v5"

	"github.com/0mega24/geode/server/internal/q"
)

const (
	wordLasts  = 30 * time.Second
	tokenLasts = 30 * 24 * time.Hour
	mostAnswer = 64 << 10 // bytes from Mojang; a profile with its skin has about 2 KB
)

// Mojang is the address that vanilla servers ask too.
const Mojang = "https://sessionserver.mojang.com"

var (
	// ErrNo has one text for all reasons, so nobody learns who is on the list.
	ErrNo = errors.New("not signed in")
	// ErrSilent means that Mojang gave no answer, so nobody gets in.
	ErrSilent = errors.New("no answer from Mojang, try again later")

	name = regexp.MustCompile(`^[A-Za-z0-9_]{1,16}$`)
)

// Check is what the mod sends after it told Mojang that it joins.
type Check struct {
	Name string `json:"name"`
	ID   string `json:"id"`
	Word string `json:"word"`
}

type Token struct {
	Token string `json:"token"`
	Until int64  `json:"until"` // milliseconds since 1970
}

type Service struct {
	db      *q.Queries
	address string
	mojang  string
	allowed map[string]bool
	client  *http.Client
	key     []byte

	lock sync.Mutex
	used map[string]time.Time // words that were checked, until they are too old anyway
}

// New takes the address that players dial, from the settings: a Host header can be a lie.
func New(db *q.Queries, address, mojang string, accounts []string) *Service {
	s := &Service{
		db: db, address: address, mojang: mojang, allowed: map[string]bool{}, key: random(32), used: map[string]time.Time{},
		client: &http.Client{
			Timeout:       5 * time.Second,
			CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
		},
	}
	for _, id := range accounts {
		s.allowed[id] = true
	}
	return s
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

// end says until when the word is good. Only a word of this server since its last start has one.
func (s *Service) end(word string) (time.Time, bool) {
	raw, err := base64.RawURLEncoding.Strict().DecodeString(word)
	if err != nil || len(raw) != 16+8+sha256.Size || !hmac.Equal(raw[24:], s.sign(raw[:24])) {
		return time.Time{}, false
	}
	end := time.UnixMilli(int64(binary.BigEndian.Uint64(raw[16:24])))
	return end, time.Now().Before(end)
}

// use is true once for each word.
func (s *Service) use(word string, end time.Time) bool {
	s.lock.Lock()
	defer s.lock.Unlock()
	for old, end := range s.used {
		if time.Now().After(end) {
			delete(s.used, old)
		}
	}
	_, before := s.used[word]
	s.used[word] = end
	return !before
}

// SignIn asks Mojang only about accounts on the list, with a word of ours that nobody used before.
func (s *Service) SignIn(ctx context.Context, c Check) (Token, error) {
	end, good := s.end(c.Word)
	if !good || !name.MatchString(c.Name) || !s.allowed[c.ID] || !s.use(c.Word, end) {
		return Token{}, ErrNo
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
	err = s.db.SetToken(ctx, q.SetTokenParams{Account: id, Hash: hash(token), Until: until})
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

func hash(token string) []byte {
	sum := sha256.Sum256([]byte(token))
	return sum[:]
}

// Account says whose token this is. Who is taken off the list is out at once, also with a good token.
func (s *Service) Account(ctx context.Context, token string) (string, error) {
	id, err := s.db.TokenAccount(ctx, hash(token))
	if errors.Is(err, pgx.ErrNoRows) || err == nil && !s.allowed[id] {
		return "", ErrNo
	}
	return id, err
}

// Plays says whether the account is on the list.
func (s *Service) Plays(account string) bool { return s.allowed[account] }

// SignOut takes the token of the account back.
func (s *Service) SignOut(ctx context.Context, account string) error {
	return s.db.EndToken(ctx, account)
}
