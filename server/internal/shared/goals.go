// Package shared keeps the goals of several players and what each of them has for it. It reads neither: the games of the
// members add up.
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
	mostReport  = 96 << 10 // bytes; 500 chests with one item each have about 50 KB
)

var (
	// ErrNo has one text for a goal that is not there and one that is not yours, so a stranger learns nothing.
	ErrNo = errors.New("no such goal")
	// ErrMany means that a member or a goal is one too many.
	ErrMany = errors.New("a goal has at most 8 members, and a player at most 20 goals")
	errBad  = errors.New("what is wanted or reported is missing or too long")
	errMake = errors.New("the maker ends the goal")

	uuid = regexp.MustCompile(`^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$`)
)

// Refused says whether the game must not ask the same again.
func Refused(err error) bool {
	for _, no := range []error{ErrNo, ErrMany, errBad, errMake} {
		if errors.Is(err, no) {
			return true
		}
	}
	return false
}

// Goal is what its maker sends. Wanted is for the games alone.
type Goal struct {
	Wanted json.RawMessage `json:"wanted"`
	Invite []string        `json:"invite"`
}

// View is a goal as one player may see it. Who did not join sees no members.
type View struct {
	Maker   string            `json:"maker"`
	Started int64             `json:"started"` // milliseconds since 1970
	State   string            `json:"state"`
	Wanted  json.RawMessage   `json:"wanted"`
	Members map[string]Member `json:"members"`
}

// Member has no report when there is none, or none that is new to the reader.
type Member struct {
	State  string          `json:"state"`
	Report json.RawMessage `json:"report,omitempty"`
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

// See gives ErrNo for who is no member, invited or not.
func (s *Service) See(ctx context.Context, id, me string) (View, error) {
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
	}
	if v.State == "" {
		return View{}, ErrNo
	}
	for _, m := range members {
		if v.State == joined && m.State != invited {
			v.Members[m.Account] = Member{m.State, m.Report}
		}
	}
	return v, nil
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
func (s *Service) Report(ctx context.Context, id, me string, report json.RawMessage) ([]string, error) {
	if len(report) == 0 || len(report) > mostReport {
		return nil, errBad
	}
	return s.change(ctx, id, me, func(db *q.Queries, _, state string) error {
		if state != joined {
			return ErrNo
		}
		return db.SetSharedGoalReport(ctx, q.SetSharedGoalReportParams{Goal: id, Account: me, Report: report})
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
