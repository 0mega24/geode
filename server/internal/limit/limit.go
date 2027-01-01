// Package limit counts what somebody asks for in fixed minutes.
package limit

import (
	"sync"
	"time"
)

type Minute struct {
	most   int
	lock   sync.Mutex
	minute int64
	count  map[string]int
}

func New(most int) *Minute { return &Minute{most: most, count: map[string]int{}} }

// Over counts one more for who, and says whether that is too much. Who is over stops nobody else.
func (m *Minute) Over(who string) bool {
	m.lock.Lock()
	defer m.lock.Unlock()
	if now := time.Now().Unix() / 60; now != m.minute {
		m.minute = now
		clear(m.count)
	}
	m.count[who]++
	return m.count[who] > m.most
}
