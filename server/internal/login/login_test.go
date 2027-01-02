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

func start(t *testing.T, db *q.Queries) (*Service, *mojang) {
	t.Helper()
	m := &mojang{joined: map[string]string{}}
	fake := httptest.NewServer(m)
	t.Cleanup(fake.Close)
	s := New(db, []byte("key"), here, fake.URL, Plays([]string{anna, ben}, nil))
	s.client.Timeout = 200 * time.Millisecond
	return s, m
}

func TestSignIn(t *testing.T) {
	db := q.New(pgtest.As(t, pgtest.New(t), pg.Players))
	s, m := start(t, db)
	word := s.Word()
	m.join(here, word)
	got, err := s.SignIn(t.Context(), Check{"Anna", anna, word})
	if err != nil {
		t.Fatal(err)
	}
	if id, err := s.Account(t.Context(), got.Token); id != anna || err != nil {
		t.Fatal(id, err)
	}
	if left := time.Until(time.UnixMilli(got.Until)); left < 29*24*time.Hour || left > 31*24*time.Hour {
		t.Error("good for", left)
	}
	if _, err := s.SignIn(t.Context(), Check{"Anna", anna, word}); !errors.Is(err, ErrNo) {
		t.Error("the same word again:", err)
	}

	word = s.Word()
	m.join(here, word)
	next, err := s.SignIn(t.Context(), Check{"Anna", anna, word})
	if err != nil {
		t.Fatal(err)
	}
	if _, err := s.Account(t.Context(), got.Token); !errors.Is(err, ErrNo) {
		t.Error("the token before the last sign-in:", err)
	}
	off := New(db, []byte("key"), here, "", Plays([]string{ben}, nil))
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

// An update starts the server anew between the word and the check.
func TestSignInGoesOnOverANewStart(t *testing.T) {
	db := q.New(pgtest.As(t, pgtest.New(t), pg.Players))
	first, err := Key(t.Context(), db)
	if err != nil {
		t.Fatal(err)
	}
	second, err := Key(t.Context(), db)
	if err != nil {
		t.Fatal(err)
	}
	before, m := start(t, db)
	before.key = first
	after := New(db, second, here, before.mojang, Plays([]string{anna}, nil))
	word := before.Word()
	m.join(here, word)
	if _, err := after.SignIn(t.Context(), Check{"Anna", anna, word}); err != nil {
		t.Error("the new one does not take the word:", err)
	}
	if _, err := before.SignIn(t.Context(), Check{"Anna", anna, word}); !errors.Is(err, ErrNo) {
		t.Error("the word is good twice:", err)
	}
}

func TestExpiredToken(t *testing.T) {
	db := q.New(pgtest.As(t, pgtest.New(t), pg.Players))
	s, _ := start(t, db)
	for text, end := range map[string]time.Duration{"old": -time.Second, "good": time.Minute} {
		if err := db.SetToken(t.Context(), q.SetTokenParams{Account: anna, Hash: hash(text), Until: time.Now().Add(end)}); err != nil {
			t.Fatal(err)
		}
		if _, err := s.Account(t.Context(), text); (err == nil) != (text == "good") {
			t.Error(text, err)
		}
	}
}

func TestRefused(t *testing.T) {
	db := q.New(pgtest.As(t, pgtest.New(t), pg.Players))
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
			s, m := start(t, db)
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
