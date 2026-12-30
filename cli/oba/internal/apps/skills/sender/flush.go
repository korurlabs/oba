package sender

import (
	"context"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/capture"
	machinetoken "github.com/korurlabs/oba-cli/internal/apps/skills/machine"
)

// flushPoll is how often a flush looks at the session's queue while the detached sender holds
// sender.lock and sends it.
const flushPoll = 250 * time.Millisecond

// Flush sends the queued batches of one session before it returns. A cloud run's VM may be
// reclaimed as soon as the session stops, and with it whatever the detached sender, which sends
// every two seconds, had not sent yet. While sender.lock is free, Flush sends the session itself,
// one round at a time; while the detached sender holds it, Flush looks every 250 ms whether the
// session still has an unsent batch. It returns nil once Skills holds every event of the session,
// and an error when ctx ends first, when Skills refuses the credential, or when Skills parked the
// session for its content. The queue is kept in every case, for the sender to send later.
func Flush(ctx context.Context, sessionID string) error {
	// Without the oba version a park after a machine name refusal is never sent again here; the
	// detached sender, which knows its version, still does.
	return flush(ctx, Config{APIURL: machinetoken.APIURL(), Token: machinetoken.Token}, sessionID)
}

// flush is Flush with the sender's configuration; only APIURL, Token and the test fields count.
func flush(ctx context.Context, cfg Config, sessionID string) error {
	stateDir, err := capture.EnsureStateDir()
	if err != nil {
		return err
	}
	s := newRun(stateDir, cfg)
	if reason, _ := s.connect(ctx, cfg); reason != "" {
		return fmt.Errorf("session %s stays queued: %s", sessionID, reason)
	}
	dir := capture.SessionDir(stateDir, sessionID)
	lockPath := filepath.Join(stateDir, lockFile)
	backoff := backoffMin
	// last is why Skills took no batch the last time it could not, for the error at the deadline.
	last := ""
	for {
		cur := s.readCursor(dir, sessionID)
		left, err := s.unsent(dir, sessionID, cur)
		if err != nil {
			return err
		}
		if !left {
			return nil
		}
		if p := cur.Parked; p != nil && p.TokenFingerprint == s.tokenFP && !s.retriesMachineNamePark(p) {
			code := ""
			if p.Code != nil {
				code = *p.Code
			}
			return fmt.Errorf("session %s stays queued: Skills refused its batch with %s, see %s",
				sessionID, strings.TrimSpace(fmt.Sprintf("%d %s", p.Status, code)), filepath.Join(stateDir, capture.LogFile))
		}

		pause := flushPoll
		lock, free, err := tryLock(lockPath)
		if err != nil {
			return err
		}
		if free {
			sent, err := s.sendSessions(ctx, []string{sessionID})
			_ = lock.Close()
			var stop *stopError
			var retry *retryError
			switch {
			case errors.As(err, &stop):
				message, stateErr := s.halt(stop)
				if stateErr != nil {
					return fmt.Errorf("session %s stays queued: %s; %w", sessionID, message, stateErr)
				}
				return fmt.Errorf("session %s stays queued: %s", sessionID, message)
			case errors.As(err, &retry):
				last = retry.reason
				pause, backoff = backoff, min(backoff*2, backoffMax)
			case err != nil && ctx.Err() != nil:
				return notFlushed(sessionID, last, ctx.Err())
			case err != nil:
				return err
			case sent > 0:
				// More may be queued than one round sends, so the next round follows at once.
				pause, backoff = 0, backoffMin
				if err := s.writeState(map[string]any{"token": tokenOK, "lastSentAt": iso(s.now())}); err != nil {
					return err
				}
			}
		}
		if err := sleepContext(ctx, pause); err != nil {
			return notFlushed(sessionID, last, err)
		}
	}
}

// SessionPlanState reports where text stands as the session's plan: queued when the session's
// queue holds it as the plan snapshot, sent when Skills also acknowledged a batch that carried that
// snapshot. A plan snapshot leaves with the next event only, so a flush that finds every event sent
// does not prove that the plan went with them.
func SessionPlanState(sessionID, text string) (queued, sent bool, err error) {
	stateDir, err := capture.EnsureStateDir()
	if err != nil {
		return false, false, err
	}
	dir := capture.SessionDir(stateDir, sessionID)
	path := filepath.Join(dir, "plans", sessionPlanFile)
	file, err := os.Open(path) // #nosec G304 -- fixed name in the session's queue directory
	if errors.Is(err, fs.ErrNotExist) {
		return false, false, nil
	}
	if err != nil {
		return false, false, fmt.Errorf("read %s: %w", path, err)
	}
	defer func() { _ = file.Close() }()

	// The time and the content come from one open file, so a snapshot replaced in between is
	// never taken for the one Skills acknowledged.
	info, err := file.Stat()
	if err != nil {
		return false, false, fmt.Errorf("read %s: %w", path, err)
	}
	content, err := io.ReadAll(file)
	if err != nil {
		return false, false, fmt.Errorf("read %s: %w", path, err)
	}
	if string(content) != text {
		return false, false, nil
	}
	var cur cursor
	if _, err := readJSON(filepath.Join(dir, cursorFile), &cur); err != nil {
		return true, false, err
	}
	return true, cur.Plans[sessionPlanFile] == info.ModTime().UnixNano(), nil
}

// unsent reports whether the session holds what the sender builds a batch of: events Skills has not
// acknowledged, or usage. Changed handoff and plan snapshots go out with the next event.
func (s *run) unsent(dir, sessionID string, cur *cursor) (bool, error) {
	events, err := s.pendingEvents(dir, cur.AcknowledgedSeq, 1, false)
	if err != nil {
		return false, fmt.Errorf("read the queue of session %s: %w", sessionID, err)
	}
	if len(events) > 0 {
		return true, nil
	}
	_, usage := s.readUsage(sessionID)
	return usage != nil, nil
}

// notFlushed is the error of a flush that ran out of time. last is why Skills took no batch the last
// time it could not, "" when Skills never answered so.
func notFlushed(sessionID, last string, err error) error {
	if last != "" {
		return fmt.Errorf("session %s did not reach Skills in time and stays queued for the sender (%s): %w", sessionID, last, err)
	}
	return fmt.Errorf("session %s did not reach Skills in time and stays queued for the sender: %w", sessionID, err)
}
