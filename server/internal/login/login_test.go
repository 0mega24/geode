package login

import (
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"sync/atomic"
	"testing"
	"testing/synctest"
	"time"

	"golang.org/x/time/rate"

	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/pgtest"
	"github.com/0mega24/geode/server/internal/q"
)

const (
	anna = "00000000-0000-4000-8000-00000000000a"
	ben  = "00000000-0000-4000-8000-00000000000b"
	here = "geode.example"
)

// mojang knows who joined what, as the real one does. It asks for no token, because we must never have one.
type mojang struct {
	joined map[string]string // name and join, then the id without lines
	asked  atomic.Int32
	answer http.HandlerFunc // in place of a real answer
}

func (m *mojang) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	m.asked.Add(1)
	if m.answer != nil {
		m.answer(w, r)
		return
	}
	id := m.joined[r.FormValue("username")+" "+r.FormValue("serverId")]
	if id == "" {
		w.WriteHeader(http.StatusNoContent)
		return
	}
	_ = json.NewEncoder(w).Encode(map[string]string{"id": id, "name": r.FormValue("username")})
}

// join is what the game of Anna does.
func (m *mojang) join(address, word string) {
	m.joined["Anna "+join(address, word)] = strings.ReplaceAll(anna, "-", "")
}

func start(t *testing.T, pool Database) (*Service, *mojang) {
	t.Helper()
	m := &mojang{joined: map[string]string{}}
	fake := httptest.NewServer(m)
	t.Cleanup(fake.Close)
	s := New(pool, []byte("key"), here, fake.URL, Plays([]string{anna, ben}, nil))
	s.client.Timeout = 200 * time.Millisecond
	return s, m
}

func TestSignIn(t *testing.T) {
	pool := pgtest.As(t, pgtest.New(t), pg.Players)
	s, m := start(t, pool)
	word := s.Word()
	m.join(here, word)
	got, err := s.SignIn(t.Context(), Check{Name: "Anna", ID: anna, Word: word})
	if err != nil {
		t.Fatal(err)
	}
	if id, err := s.Account(t.Context(), got.Token); id != anna || err != nil {
		t.Fatal(id, err)
	}
	if left := time.Until(time.UnixMilli(got.Until)); left < 29*24*time.Hour || left > 31*24*time.Hour {
		t.Error("good for", left)
	}
	if _, err := s.SignIn(t.Context(), Check{Name: "Anna", ID: anna, Word: word}); !errors.Is(err, ErrNo) {
		t.Error("the same word again:", err)
	}

	word = s.Word()
	m.join(here, word)
	next, err := s.SignIn(t.Context(), Check{Name: "Anna", ID: anna, Word: word})
	if err != nil {
		t.Fatal(err)
	}
	if _, err := s.Account(t.Context(), got.Token); !errors.Is(err, ErrNo) {
		t.Error("the token before the last sign-in:", err)
	}
	off := New(pool, []byte("key"), here, "", Plays([]string{ben}, nil))
	if _, err := off.Account(t.Context(), next.Token); !errors.Is(err, ErrNo) {
		t.Error("taken off the list:", err)
	}
	if err := s.SignOut(t.Context(), anna); err != nil {
		t.Fatal(err)
	}
	if _, err := s.Account(t.Context(), next.Token); !errors.Is(err, ErrNo) {
		t.Error("signed out:", err)
	}
}

// Who was signed in before, and of whom there is nothing now, has deleted all on another PC.
func TestDeletedElsewhere(t *testing.T) {
	pool := pgtest.As(t, pgtest.New(t), pg.Players)
	db := q.New(pool)
	s, m := start(t, pool)
	signIn := func(again bool) error {
		word := s.Word()
		m.join(here, word)
		_, err := s.SignIn(t.Context(), Check{Name: "Anna", ID: anna, Word: word, Again: again})
		return err
	}
	if err := signIn(true); !errors.Is(err, ErrGone) {
		t.Error("nothing is known of her:", err)
	}
	if isKnown, err := db.IsKnown(t.Context(), anna); isKnown || err != nil {
		t.Error("and now there is something:", err)
	}
	if err := signIn(false); err != nil {
		t.Error("she says yes anew:", err)
	}
	if err := signIn(true); err != nil {
		t.Error("she is known:", err)
	}
}

// Who plays each day would else never read the name of the new one.
func TestAnotherCompanyEndsTheSignIn(t *testing.T) {
	s, m := start(t, pgtest.As(t, pgtest.New(t), pg.Players))
	signIn := func(again bool) string {
		word := s.Word()
		m.join(here, word)
		got, err := s.SignIn(t.Context(), Check{Name: "Anna", ID: anna, Word: word, Again: again})
		if err != nil {
			t.Fatal(err)
		}
		return got.Token
	}
	token := signIn(false)
	s.Behind = "Cloudflare"
	if _, err := s.Account(t.Context(), token); !errors.Is(err, ErrNo) {
		t.Error("the sign-in from before goes on:", err)
	}
	if id, err := s.Account(t.Context(), signIn(true)); id != anna || err != nil {
		t.Error("she cannot sign in anew:", id, err)
	}
}

// Who plays stays signed in. Who shares no goal would else be taken for somebody who deleted all.
func TestSignInGoesOnForWhoPlays(t *testing.T) {
	pool := pgtest.As(t, pgtest.New(t), pg.Players)
	db := q.New(pool)
	s, _ := start(t, pool)
	day := 24 * time.Hour
	for left, want := range map[time.Duration]time.Duration{day: tokenLasts, tokenLasts - day/2: tokenLasts - day/2} {
		if err := db.SetToken(t.Context(), q.SetTokenParams{Account: anna, Hash: hash("word"), Until: time.Now().Add(left)}); err != nil {
			t.Fatal(err)
		}
		if _, err := s.Account(t.Context(), "word"); err != nil {
			t.Fatal(err)
		}
		got, err := db.TokenAccount(t.Context(), hash("word"))
		if off := time.Until(got.Until) - want; err != nil || off.Abs() > time.Minute {
			t.Errorf("%v before the end: good for %v, want %v: %v", left, time.Until(got.Until), want, err)
		}
	}
}

// One word, sent again and again, must not take the questions of everybody.
func TestUsedWordAsksNothing(t *testing.T) {
	pool := pgtest.As(t, pgtest.New(t), pg.Players)
	s, m := start(t, pool)
	s.asks = rate.NewLimiter(0, 2)
	word := s.Word()
	m.join(here, word)
	for _, again := range []string{word, word, word + "\n", word[:9] + "\r\n" + word[9:], word} {
		_, _ = s.SignIn(t.Context(), Check{Name: "Anna", ID: anna, Word: again})
	}
	word = s.Word()
	m.join(here, word)
	if _, err := s.SignIn(t.Context(), Check{Name: "Anna", ID: anna, Word: word}); err != nil || m.asked.Load() != 2 {
		t.Errorf("%v after %d questions", err, m.asked.Load())
	}
}

// An update starts the server anew between the word and the check.
func TestSignInGoesOnOverANewStart(t *testing.T) {
	pool := pgtest.As(t, pgtest.New(t), pg.Players)
	db := q.New(pool)
	first, err := Key(t.Context(), db)
	if err != nil {
		t.Fatal(err)
	}
	second, err := Key(t.Context(), db)
	if err != nil {
		t.Fatal(err)
	}
	before, m := start(t, pool)
	before.key = first
	after := New(pool, second, here, before.mojang, Plays([]string{anna}, nil))
	word := before.Word()
	m.join(here, word)
	if _, err := after.SignIn(t.Context(), Check{Name: "Anna", ID: anna, Word: word}); err != nil {
		t.Error("the new one does not take the word:", err)
	}
	if _, err := before.SignIn(t.Context(), Check{Name: "Anna", ID: anna, Word: word}); !errors.Is(err, ErrNo) {
		t.Error("the word is good twice:", err)
	}
}

func TestExpiredToken(t *testing.T) {
	pool := pgtest.As(t, pgtest.New(t), pg.Players)
	db := q.New(pool)
	s, _ := start(t, pool)
	for text, end := range map[string]time.Duration{"old": -time.Second, "good": time.Minute} {
		if err := db.SetToken(t.Context(), q.SetTokenParams{Account: anna, Hash: hash(text), Until: time.Now().Add(end)}); err != nil {
			t.Fatal(err)
		}
		if _, err := s.Account(t.Context(), text); (err == nil) != (text == "good") {
			t.Error(text, err)
		}
	}
	if err := db.SetToken(t.Context(), q.SetTokenParams{Account: ben, Hash: hash("old one of Ben"), Until: time.Now().Add(-time.Second)}); err != nil {
		t.Fatal(err)
	}
	_, _ = s.SignIn(t.Context(), Check{Name: "Anna", ID: anna, Word: s.Word()})
	if isKnown, err := db.IsKnown(t.Context(), ben); isKnown || err != nil {
		t.Error("the row of an old token stays:", err)
	}
}

func TestRefused(t *testing.T) {
	pool := pgtest.As(t, pgtest.New(t), pg.Players)
	status := func(code int) http.HandlerFunc {
		return func(w http.ResponseWriter, _ *http.Request) { w.WriteHeader(code) }
	}
	for name, c := range map[string]struct {
		who     Check
		address string           // that the game dialled
		answer  http.HandlerFunc // of Mojang
		want    error
		asked   int
	}{
		"Mojang says no":            {who: Check{Name: "Ben", ID: anna}, want: ErrNo, asked: 1},
		"asked by a copy of us":     {address: "copy.example", want: ErrNo, asked: 1},
		"another account":           {who: Check{Name: "Anna", ID: ben}, want: ErrNo, asked: 1},
		"not on the list":           {who: Check{Name: "Anna", ID: "00000000-0000-4000-8000-00000000000c"}, want: ErrNo},
		"a name that asks for more": {who: Check{Name: "Anna&x=1", ID: anna}, want: ErrNo},
		"a word of nobody":          {who: Check{Name: "Anna", ID: anna, Word: strings.Repeat("w", 75)}, want: ErrNo},
		"Mojang is broken":          {answer: status(500), want: ErrSilent, asked: 1},
		"Mojang sends us elsewhere": {answer: http.RedirectHandler("/yes", http.StatusFound).ServeHTTP, want: ErrSilent, asked: 1},
		"Mojang talks nonsense":     {answer: func(w http.ResponseWriter, _ *http.Request) { _, _ = w.Write([]byte("<html>")) }, want: ErrSilent, asked: 1},
		"Mojang is silent":          {answer: func(_ http.ResponseWriter, r *http.Request) { <-r.Context().Done() }, want: ErrSilent, asked: 1},
	} {
		t.Run(name, func(t *testing.T) {
			s, m := start(t, pool)
			m.answer = c.answer
			if c.who.Name == "" {
				c.who = Check{Name: "Anna", ID: anna}
			}
			if c.who.Word == "" {
				c.who.Word = s.Word()
			}
			if c.address == "" {
				c.address = here
			}
			m.join(c.address, c.who.Word)
			if _, err := s.SignIn(t.Context(), c.who); !errors.Is(err, c.want) {
				t.Errorf("%v, want %v", err, c.want)
			}
			if got := int(m.asked.Load()); got != c.asked {
				t.Errorf("Mojang was asked %d times, want %d", got, c.asked)
			}
		})
	}
}

func TestWordLastsHalfAMinute(t *testing.T) {
	synctest.Test(t, func(t *testing.T) {
		s, other := New(nil, []byte("key"), here, "", nil), New(nil, []byte("other"), here, "", nil)
		word := s.Word()
		if _, good := other.end(word); good {
			t.Error("another key takes our word")
		}
		time.Sleep(29 * time.Second)
		if _, good := s.end(word); !good {
			t.Error("too old after 29 seconds")
		}
		time.Sleep(2 * time.Second)
		if _, good := s.end(word); good {
			t.Error("still good after 31 seconds")
		}
	})
}

func TestJoinSamples(t *testing.T) {
	text, err := os.ReadFile("../../schema/together.sample.json")
	if err != nil {
		t.Fatal(err)
	}
	var samples struct {
		Joins []struct{ Address, Word, Join string }
	}
	if err := json.Unmarshal(text, &samples); err != nil || len(samples.Joins) == 0 {
		t.Fatal(err)
	}
	for _, s := range samples.Joins {
		if got := join(s.Address, s.Word); got != s.Join {
			t.Errorf("%s: %s, want %s", s.Address, got, s.Join)
		}
	}
}

func TestPlays(t *testing.T) {
	all := []string{Everybody}
	for name, c := range map[string]struct {
		list, banned []string
		id           string
		want         bool
	}{
		"on the list":             {list: []string{ben, anna}, id: anna, want: true},
		"not on it":               {list: []string{ben}, id: anna},
		"no list":                 {id: anna},
		"open to all":             {list: all, id: anna, want: true},
		"banned from an open one": {list: all, banned: []string{anna}, id: anna},
		"banned from a list":      {list: []string{anna}, banned: []string{anna}, id: anna},
		"another one is banned":   {list: all, banned: []string{ben}, id: anna, want: true},
		"no account":              {list: all, id: Everybody},
	} {
		if got := Plays(c.list, c.banned)(c.id); got != c.want {
			t.Errorf("%s: %v, want %v", name, got, c.want)
		}
	}
}
