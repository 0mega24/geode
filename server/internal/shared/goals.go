package shared

import (
	"context"
	"encoding/json"
	"errors"
	"time"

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
	mostGoals   = 20 // that one player is in
)

var (
	// ErrNo has one text for a goal that is not there and one that is not yours, so a stranger learns nothing.
	ErrNo = errors.New("no such goal")
	// ErrMany means that a member or a goal is one too many.
	ErrMany = errors.New("a goal has at most 8 members, and a player at most 20 goals")
)

// BadError is a message that is never right, whenever it is sent.
type BadError struct{ error }

type Service struct {
	Pool *pgxpool.Pool
	// Plays says who may sign in. Of others not even the account is kept.
	Plays func(account string) bool
}

func (s *Service) List(ctx context.Context, me string) ([]View, error) {
	db := q.New(s.Pool)
	goals, err := db.SharedGoals(ctx, me)
	if err != nil {
		return nil, err
	}
	ids := make([]string, len(goals))
	for i, g := range goals {
		ids[i] = g.ID
	}
	members, err := membersOf(ctx, db, ids...)
	if err != nil {
		return nil, err
	}
	out := []View{}
	for _, g := range goals {
		v, err := view(q.LockSharedGoalRow(g), members[g.ID], me)
		// They may have left between the two questions.
		if errors.Is(err, ErrNo) {
			continue
		}
		if err != nil {
			return nil, err
		}
		out = append(out, v)
	}
	return out, nil
}

// Put makes a goal or changes the items of one that me made, and invites more players.
func (s *Service) Put(ctx context.Context, id, me string, g Goal) (View, error) {
	if err := g.check(); err != nil {
		return View{}, BadError{err}
	}
	items, err := json.Marshal(g.Items)
	if err != nil {
		return View{}, err
	}
	return s.change(ctx, id, me, func(db *q.Queries) error {
		rows, err := db.SetSharedGoal(ctx, q.SetSharedGoalParams{ID: id, Maker: me, Owned: g.Counts == owned, Items: items})
		if err != nil {
			return err
		}
		if rows == 0 {
			return ErrNo
		}
		add := func(account, state string) error {
			return db.AddSharedGoalMember(ctx, q.AddSharedGoalMemberParams{Goal: id, Account: account, State: state})
		}
		if err := add(me, joined); err != nil {
			return err
		}
		for _, account := range g.Invite {
			if s.Plays(account) {
				if err := add(account, invited); err != nil {
					return err
				}
			}
		}
		members, err := membersOf(ctx, db, id)
		if err == nil && len(members[id]) > mostMembers {
			err = ErrMany
		}
		return errors.Join(err, few(ctx, db, me))
	})
}

func (s *Service) Join(ctx context.Context, id, me string) (View, error) {
	return s.change(ctx, id, me, func(db *q.Queries) error {
		if _, _, err := find(ctx, db, id, me); err != nil {
			return err
		}
		err := db.SetSharedGoalState(ctx, q.SetSharedGoalStateParams{Goal: id, Account: me, State: joined})
		return errors.Join(err, few(ctx, db, me))
	})
}

// Leave keeps what was gained and lets the player come back, unless they want to be forgotten. The maker ends the goal.
func (s *Service) Leave(ctx context.Context, id, me string, forget bool) error {
	return pgx.BeginFunc(ctx, s.Pool, func(tx pgx.Tx) error {
		db := q.New(tx)
		g, members, err := find(ctx, db, id, me)
		if err != nil {
			return err
		}
		if g.Maker == me {
			return BadError{errors.New("the maker ends the goal")}
		}
		if forget || stateOf(members, me) == invited {
			return db.ForgetSharedGoalMember(ctx, q.ForgetSharedGoalMemberParams{Goal: id, Account: me})
		}
		return db.SetSharedGoalState(ctx, q.SetSharedGoalStateParams{Goal: id, Account: me, State: left})
	})
}

// End forgets the goal and all totals in it.
func (s *Service) End(ctx context.Context, id, me string) error {
	return pgx.BeginFunc(ctx, s.Pool, func(tx pgx.Tx) error {
		db := q.New(tx)
		g, _, err := find(ctx, db, id, me)
		if err != nil {
			return err
		}
		if g.Maker != me {
			return ErrNo
		}
		return db.EndSharedGoal(ctx, id)
	})
}

// Report takes the total of a member who joined, and answers with the new sum.
func (s *Service) Report(ctx context.Context, id, me string, r Report) (View, error) {
	if err := r.check(); err != nil {
		return View{}, BadError{err}
	}
	return s.change(ctx, id, me, func(db *q.Queries) error {
		g, members, err := find(ctx, db, id, me)
		if err != nil {
			return err
		}
		if stateOf(members, me) != joined {
			return ErrNo
		}
		var items Counts
		if err := json.Unmarshal(g.Items, &items); err != nil {
			return err
		}
		var old Report
		for _, m := range members {
			if m.account == me {
				old = m.report
			}
		}
		text, err := json.Marshal(r.only(items).after(old, g.Owned, time.Now().UnixMilli()))
		if err != nil {
			return err
		}
		return db.SetSharedGoalReport(ctx, q.SetSharedGoalReportParams{Goal: id, Account: me, Report: text})
	})
}

// change does one thing to a goal, all or nothing, and shows the goal as it is then.
func (s *Service) change(ctx context.Context, id, me string, do func(*q.Queries) error) (View, error) {
	var out View
	if !uuid.MatchString(id) {
		return out, ErrNo
	}
	err := pgx.BeginFunc(ctx, s.Pool, func(tx pgx.Tx) error {
		db := q.New(tx)
		if err := do(db); err != nil {
			return err
		}
		g, members, err := find(ctx, db, id, me)
		if err != nil {
			return err
		}
		out, err = view(g, members, me)
		return err
	})
	return out, err
}

// find is the one gate to a goal: who is no member, invited or not, gets ErrNo. It holds the goal until the end of the
// transaction, so two reports of one player do not overwrite each other.
func find(ctx context.Context, db *q.Queries, id, me string) (q.LockSharedGoalRow, []member, error) {
	if !uuid.MatchString(id) {
		return q.LockSharedGoalRow{}, nil, ErrNo
	}
	g, err := db.LockSharedGoal(ctx, id)
	if errors.Is(err, pgx.ErrNoRows) {
		return g, nil, ErrNo
	}
	if err != nil {
		return g, nil, err
	}
	members, err := membersOf(ctx, db, id)
	if err == nil && stateOf(members[id], me) == "" {
		err = ErrNo
	}
	return g, members[id], err
}

func membersOf(ctx context.Context, db *q.Queries, goals ...string) (map[string][]member, error) {
	rows, err := db.SharedGoalMembers(ctx, goals)
	if err != nil {
		return nil, err
	}
	out := map[string][]member{}
	for _, row := range rows {
		m := member{account: row.Account, state: row.State}
		if err := json.Unmarshal(row.Report, &m.report); err != nil {
			return nil, err
		}
		out[row.Goal] = append(out[row.Goal], m)
	}
	return out, nil
}

// stateOf is empty for who is no member.
func stateOf(members []member, account string) string {
	for _, m := range members {
		if m.account == account {
			return m.state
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

func view(g q.LockSharedGoalRow, members []member, me string) (View, error) {
	v := View{
		ID: g.ID, Maker: g.Maker, Counts: gained, Started: g.StartedAt.UnixMilli(), State: stateOf(members, me),
		Have: Counts{}, Mine: Counts{}, Members: []string{},
	}
	if v.State == "" {
		return v, ErrNo
	}
	if g.Owned {
		v.Counts = owned
	}
	if err := json.Unmarshal(g.Items, &v.Items); err != nil {
		return v, err
	}
	if v.State != joined {
		return v, nil
	}
	v.Have, v.Mine = count(v.Items, g.Owned, members, me)
	for _, m := range members {
		if m.state == joined {
			v.Members = append(v.Members, m.account)
		}
	}
	return v, nil
}
