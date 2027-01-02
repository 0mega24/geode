// Package shared keeps the goals of several players and what each of them has for it. It can read neither: both are
// locked with keys that only the games of the members have, and those add up.
package shared

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"regexp"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/0mega24/geode/server/internal/q"
)

const (
	invited = "invited"
	joined  = "joined"
	left    = "left"
)

const (
	mostMembers = 8
	mostGuests  = mostMembers - 1
	mostGoals   = 20       // that one player is in
	mostWanted  = 8 << 10  // bytes; 32 items have about 2 KB
	mostReport  = 96 << 10 // bytes; 500 chests with one item each have about 70 KB
	mostPCs     = 4        // of one player, the last ones used
	mostPC      = 100      // bytes
	mostCard    = 4 << 10  // bytes; about 2 KB with the signature of Mojang
	mostRing    = 4 << 10  // bytes; 16 keys have about 3 KB
)

var (
	// ErrNo has one text for a goal that is not there and one that is not yours, so a stranger learns nothing.
	ErrNo = errors.New("no such goal")
	// ErrMany means that a member or a goal is one too many.
	ErrMany = errors.New("a goal has at most 8 members, and a player at most 20 goals")
	errBad  = errors.New("what is wanted or reported is missing or too long")
	errMake = errors.New("the maker ends the goal")
	errCard = errors.New("the key of this PC is missing or too long")
	errLate = errors.New("the keys of this goal are newer")

	uuid = regexp.MustCompile(`^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$`)
)

// Refused says whether the game must not ask the same again.
func Refused(err error) bool {
	for _, no := range []error{ErrNo, ErrMany, errBad, errMake, errCard, errLate} {
		if errors.Is(err, no) {
			return true
		}
	}
	return false
}

// Goal is what its maker sends. Wanted is for the games alone.
type Goal struct {
	Wanted string   `json:"wanted"`
	Invite []string `json:"invite"`
}

// Keys are the keys of a goal, locked for one PC each. Those of the next round take the place of all before; those of the
// same round are for PCs that have none yet.
type Keys struct {
	Round int32  `json:"round"`
	Rings []Ring `json:"rings"`
}

// Ring is for one PC of one player.
type Ring struct {
	Account string `json:"account"`
	PC      string `json:"pc"`
	Ring    string `json:"ring"`
}

// View is a goal as one player may see it. Who did not join sees no members, but the PCs of all, to check who made it.
type View struct {
	Maker   string                       `json:"maker"`
	Started int64                        `json:"started"` // milliseconds since 1970
	State   string                       `json:"state"`
	Wanted  string                       `json:"wanted"`
	Members map[string]Member            `json:"members"`
	Round   int32                        `json:"round"`
	Ring    string                       `json:"ring,omitempty"` // for the PC that asks
	Ringed  map[string][]string          `json:"ringed"`         // the PCs that have a ring, by account
	PCs     map[string][]json.RawMessage `json:"pcs,omitempty"`  // left out when they are not new to the reader
}

// Member has no report when there is none, or none that is new to the reader.
type Member struct {
	State  string  `json:"state"`
	Report *string `json:"report,omitempty"`
}

// Service gives back all whom a change concerns, so that they can be told.
type Service struct {
	Pool *pgxpool.Pool
	// Plays says who may sign in. Of others not even the account is kept.
	Plays func(account string) bool
}

// Mine are the ids of all goals that me is in or invited to.
func (s *Service) Mine(ctx context.Context, me string) ([]string, error) {
	return q.New(s.Pool).SharedGoals(ctx, me)
}

// Use keeps the public key of the PC that me plays on, and says who has to hear of which goal for it. That are all, also
// when the key is known: in an update me may have done something at the old server, which told only its own players.
func (s *Service) Use(ctx context.Context, me, pc string, card json.RawMessage) (map[string][]string, error) {
	if pc == "" || len(pc) > mostPC || len(card) > mostCard {
		return nil, errCard
	}
	concerns := map[string][]string{}
	err := pgx.BeginFunc(ctx, s.Pool, func(tx pgx.Tx) error {
		db := q.New(tx)
		if err := db.SetPlayerPC(ctx, q.SetPlayerPCParams{Account: me, Pc: pc, Card: card}); err != nil {
			return err
		}
		if err := db.KeepPlayerPCs(ctx, q.KeepPlayerPCsParams{Account: me, Most: mostPCs}); err != nil {
			return err
		}
		ids, err := db.SharedGoals(ctx, me)
		if err != nil {
			return err
		}
		for _, id := range ids {
			members, err := db.SharedGoalMembers(ctx, id)
			if err != nil {
				return err
			}
			concerns[id] = accounts(members)
		}
		return nil
	})
	return concerns, err
}

// Own is all that the server keeps of me, as it stands there.
func (s *Service) Own(ctx context.Context, me string) (json.RawMessage, error) {
	return q.New(s.Pool).OwnData(ctx, me)
}

// Forget ends the goals of me, takes me out of all others with what I had for them, and drops the keys of my PCs.
func (s *Service) Forget(ctx context.Context, me string) (map[string][]string, error) {
	ids, err := s.Mine(ctx, me)
	if err != nil {
		return nil, err
	}
	concerns := map[string][]string{}
	for _, id := range ids {
		all, err := s.End(ctx, id, me)
		if errors.Is(err, ErrNo) {
			all, err = s.Leave(ctx, id, me, true)
		}
		if err != nil && !errors.Is(err, ErrNo) {
			return concerns, err
		}
		concerns[id] = all
	}
	return concerns, pgx.BeginFunc(ctx, s.Pool, func(tx pgx.Tx) error {
		db := q.New(tx)
		return errors.Join(db.ForgetSharedGoalRings(ctx, me), db.DropPlayerPCs(ctx, me))
	})
}

// See gives ErrNo for who is no member, invited or not. The ring is the one for the PC pc.
func (s *Service) See(ctx context.Context, id, me, pc string) (View, error) {
	db := q.New(s.Pool)
	g, err := db.SharedGoal(ctx, id)
	if errors.Is(err, pgx.ErrNoRows) {
		return View{}, ErrNo
	}
	if err != nil {
		return View{}, err
	}
	members, err := db.SharedGoalMembers(ctx, id)
	if err != nil {
		return View{}, err
	}
	v := View{
		Maker: g.Maker, Started: g.StartedAt.UnixMilli(), State: stateOf(members, me), Wanted: g.Wanted, Members: map[string]Member{},
		Round: g.Round, Ringed: map[string][]string{}, PCs: map[string][]json.RawMessage{},
	}
	if v.State == "" {
		return View{}, ErrNo
	}
	for _, m := range members {
		if v.State == joined && m.State != invited {
			v.Members[m.Account] = Member{m.State, m.Report}
		}
		v.PCs[m.Account] = []json.RawMessage{}
	}
	pcs, err := db.SharedGoalPCs(ctx, id)
	if err != nil {
		return View{}, err
	}
	for _, p := range pcs {
		v.PCs[p.Account] = append(v.PCs[p.Account], p.Card)
	}
	rings, err := db.SharedGoalRings(ctx, id)
	if err != nil {
		return View{}, err
	}
	for _, r := range rings {
		v.Ringed[r.Account] = append(v.Ringed[r.Account], r.Pc)
		if r.Account == me && r.Pc == pc && v.State != left {
			v.Ring = r.Ring
		}
	}
	return v, nil
}

// Lock takes the keys of a goal from any member who joined. Of two with the same next round the first wins.
func (s *Service) Lock(ctx context.Context, id, me string, k Keys) ([]string, error) {
	if len(k.Rings) > mostMembers*mostPCs {
		return nil, errBad
	}
	return s.change(ctx, id, me, func(db *q.Queries, _, state string) error {
		if state != joined {
			return ErrNo
		}
		isNew, err := db.NextSharedGoalRound(ctx, q.NextSharedGoalRoundParams{ID: id, Round: k.Round})
		if err != nil {
			return err
		}
		if isNew == 1 {
			err = db.DropSharedGoalRings(ctx, id)
		} else if now, e := db.SharedGoalRound(ctx, id); e != nil {
			err = e
		} else if now != k.Round {
			err = errLate
		}
		if err != nil {
			return err
		}
		for _, r := range k.Rings {
			if r.Ring == "" || len(r.Ring) > mostRing || !uuid.MatchString(r.Account) {
				return errBad
			}
			err := db.AddSharedGoalRing(ctx, q.AddSharedGoalRingParams{Goal: id, Account: r.Account, Pc: r.PC, Ring: r.Ring})
			if err != nil {
				return err
			}
		}
		return nil
	})
}

// Put makes a goal or changes what one that me made wants, and invites more players.
func (s *Service) Put(ctx context.Context, id, me string, g Goal) ([]string, error) {
	if !uuid.MatchString(id) {
		return nil, ErrNo
	}
	if len(g.Wanted) == 0 || len(g.Wanted) > mostWanted {
		return nil, errBad
	}
	if len(g.Invite) > mostGuests {
		return nil, ErrMany
	}
	var all []string
	err := pgx.BeginFunc(ctx, s.Pool, func(tx pgx.Tx) error {
		db := q.New(tx)
		rows, err := db.SetSharedGoal(ctx, q.SetSharedGoalParams{ID: id, Maker: me, Wanted: g.Wanted})
		if err != nil {
			return err
		}
		if rows == 0 {
			return ErrNo
		}
		if err := db.AddSharedGoalMember(ctx, q.AddSharedGoalMemberParams{Goal: id, Account: me, State: joined}); err != nil {
			return err
		}
		for _, account := range g.Invite {
			if !s.Plays(account) {
				continue
			}
			err := db.AddSharedGoalMember(ctx, q.AddSharedGoalMemberParams{Goal: id, Account: account, State: invited})
			if err != nil {
				return err
			}
		}
		members, err := db.SharedGoalMembers(ctx, id)
		if err != nil {
			return err
		}
		if len(members) > mostMembers {
			return ErrMany
		}
		all = accounts(members)
		return few(ctx, db, me)
	})
	return all, err
}

func (s *Service) Join(ctx context.Context, id, me string) ([]string, error) {
	return s.change(ctx, id, me, func(db *q.Queries, _, _ string) error {
		err := db.SetSharedGoalState(ctx, q.SetSharedGoalStateParams{Goal: id, Account: me, State: joined})
		if err != nil {
			return err
		}
		return few(ctx, db, me)
	})
}

// Leave keeps what was gained and lets the player come back, unless they want to be forgotten. The maker ends the goal.
func (s *Service) Leave(ctx context.Context, id, me string, forget bool) ([]string, error) {
	return s.change(ctx, id, me, func(db *q.Queries, maker, state string) error {
		if maker == me {
			return errMake
		}
		if forget || state == invited {
			return db.ForgetSharedGoalMember(ctx, q.ForgetSharedGoalMemberParams{Goal: id, Account: me})
		}
		return db.SetSharedGoalState(ctx, q.SetSharedGoalStateParams{Goal: id, Account: me, State: left})
	})
}

// End forgets the goal and all that was reported for it.
func (s *Service) End(ctx context.Context, id, me string) ([]string, error) {
	return s.change(ctx, id, me, func(db *q.Queries, maker, _ string) error {
		if maker != me {
			return ErrNo
		}
		return db.EndSharedGoal(ctx, id)
	})
}

// Report takes what a member who joined has now. It takes the place of the report before.
func (s *Service) Report(ctx context.Context, id, me, report string) ([]string, error) {
	if len(report) == 0 || len(report) > mostReport {
		return nil, errBad
	}
	return s.change(ctx, id, me, func(db *q.Queries, _, state string) error {
		if state != joined {
			return ErrNo
		}
		return db.SetSharedGoalReport(ctx, q.SetSharedGoalReportParams{Goal: id, Account: me, Report: &report})
	})
}

// change is the one gate to a goal: who is no member, invited or not, gets ErrNo. It holds the goal until it is done, and
// does all or nothing. do gets the maker and the state of me.
func (s *Service) change(
	ctx context.Context, id, me string, do func(db *q.Queries, maker, state string) error,
) ([]string, error) {
	if !uuid.MatchString(id) {
		return nil, ErrNo
	}
	var all []string
	err := pgx.BeginFunc(ctx, s.Pool, func(tx pgx.Tx) error {
		db := q.New(tx)
		maker, err := db.LockSharedGoal(ctx, id)
		if errors.Is(err, pgx.ErrNoRows) {
			return ErrNo
		}
		if err != nil {
			return err
		}
		members, err := db.SharedGoalMembers(ctx, id)
		if err != nil {
			return err
		}
		state := stateOf(members, me)
		if state == "" {
			return ErrNo
		}
		all = accounts(members)
		return do(db, maker, state)
	})
	if err != nil && !Refused(err) {
		err = fmt.Errorf("goal %s: %w", id, err)
	}
	return all, err
}

func accounts(members []q.SharedGoalMembersRow) []string {
	all := make([]string, len(members))
	for i, m := range members {
		all[i] = m.Account
	}
	return all
}

// stateOf is empty for who is no member.
func stateOf(members []q.SharedGoalMembersRow, account string) string {
	for _, m := range members {
		if m.Account == account {
			return m.State
		}
	}
	return ""
}

func few(ctx context.Context, db *q.Queries, me string) error {
	n, err := db.CountJoinedGoals(ctx, me)
	if err == nil && n > mostGoals {
		err = ErrMany
	}
	return err
}
