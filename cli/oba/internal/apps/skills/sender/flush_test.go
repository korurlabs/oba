package sender

import (
	"context"
	"errors"
	"fmt"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/capture"
	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

// These tests run Flush as the record hook of a cloud run does: the real ingest client, the
// credential machine.Token gives in a cloud run, and real time.

// cloudFlush makes the test a cloud run against skills.
func cloudFlush(t *testing.T, skillsURL string) {
	t.Helper()
	byVariable(t)
	t.Setenv(config.EnvAPIURL, skillsURL)
}

// holdLock holds sender.lock as a detached sender does, until the returned release runs.
func holdLock(t *testing.T, state string) (release func()) {
	t.Helper()
	held, err := os.OpenFile(filepath.Join(state, lockFile), os.O_CREATE|os.O_RDWR, 0o600) // #nosec G304 -- the test's state directory
	if err != nil {
		t.Fatal(err)
	}
	if err := flockNB(held); err != nil {
		t.Fatal(err)
	}
	var once atomic.Bool
	release = func() {
		if once.CompareAndSwap(false, true) {
			_ = held.Close()
		}
	}
	t.Cleanup(release)
	return release
}

// acknowledged is the seq Skills acknowledged of the session in dir.
func acknowledged(t *testing.T, dir string) int64 {
	t.Helper()
	var cur cursor
	if _, err := readJSON(filepath.Join(dir, cursorFile), &cur); err != nil {
		t.Fatal(err)
	}
	return cur.AcknowledgedSeq
}

// flushWithin runs Flush with a deadline of bound and fails the test when it has not returned
// well after it: a flush must never outlast the stop it runs in.
func flushWithin(t *testing.T, bound time.Duration, sessionID string) (time.Duration, error) {
	t.Helper()
	ctx, cancel := context.WithTimeout(context.Background(), bound)
	defer cancel()
	start := time.Now()
	done := make(chan error, 1)
	go func() { done <- Flush(ctx, sessionID) }()
	select {
	case err := <-done:
		return time.Since(start), err
	case <-time.After(bound + 5*time.Second):
		t.Fatalf("Flush ran %s past its deadline of %s", 5*time.Second, bound)
		return 0, nil
	}
}

func TestFlush_sendsEveryQueuedBatchBeforeItReturns(t *testing.T) {
	state := flowEnv(t)
	// More events than one batch carries: three batches.
	dir := queueSession(t, state, flowSession, 2*batchEvents+1, false)
	skills := newCloudSkills(t, http.StatusOK)
	cloudFlush(t, skills.URL)

	_, err := flushWithin(t, 20*time.Second, flowSession)
	if err != nil {
		t.Fatalf("Flush = %v; log:\n%s", err, logText(t, state))
	}
	headers, _ := skills.seen()
	if len(headers) != 3 {
		t.Fatalf("Skills got %d batches, want 3", len(headers))
	}
	if got := acknowledged(t, dir); got != 2*batchEvents+1 {
		t.Fatalf("acknowledged seq = %d, want %d: the queue is not empty", got, 2*batchEvents+1)
	}
	if got := readSenderState(t, state)["token"]; got != tokenOK {
		t.Fatalf("state token = %v, want %q", got, tokenOK)
	}
}

func TestFlush_withNothingQueuedReturnsAtOnce(t *testing.T) {
	state := flowEnv(t)
	dir := queueSession(t, state, flowSession, 2, false)
	writeFile(t, filepath.Join(dir, cursorFile), `{"acknowledgedSeq":2,"handoffs":{},"plans":{}}`)
	skills := newCloudSkills(t, http.StatusOK)
	cloudFlush(t, skills.URL)
	if _, err := flushWithin(t, time.Second, flowSession); err != nil {
		t.Fatal(err)
	}
	if headers, _ := skills.seen(); len(headers) != 0 {
		t.Fatalf("Skills got %d batches, want none for an acknowledged session", len(headers))
	}
}

func TestFlush_waitsForTheDetachedSenderThatHoldsTheLock(t *testing.T) {
	t.Run("the sender sends the session", func(t *testing.T) {
		state := flowEnv(t)
		dir := queueSession(t, state, flowSession, 2, false)
		skills := newCloudSkills(t, http.StatusOK)
		cloudFlush(t, skills.URL)
		release := holdLock(t, state)

		// The detached sender gets the session's events to Skills after a while, holding the lock
		// throughout.
		const sends = 600 * time.Millisecond
		sent := make(chan error, 1)
		go func() {
			time.Sleep(sends)
			sent <- writeCursor(dir, &cursor{AcknowledgedSeq: 2, Handoffs: map[string]int64{}, Plans: map[string]int64{}})
		}()
		took, err := flushWithin(t, 20*time.Second, flowSession)
		release()
		if sendErr := <-sent; sendErr != nil {
			t.Fatal(sendErr)
		}
		if err != nil {
			t.Fatalf("Flush = %v, want nil once the sender sent the session", err)
		}
		if took < sends {
			t.Fatalf("Flush returned after %s, before the sender sent the session at %s", took, sends)
		}
		if took > sends+2*time.Second {
			t.Fatalf("Flush returned %s after the sender sent the session; it looks every %s", took-sends, flushPoll)
		}
		if headers, _ := skills.seen(); len(headers) != 0 {
			t.Fatalf("Flush sent %d batches while the detached sender held the lock, want none", len(headers))
		}
	})

	t.Run("the sender exits and Flush sends", func(t *testing.T) {
		state := flowEnv(t)
		dir := queueSession(t, state, flowSession, 2, false)
		skills := newCloudSkills(t, http.StatusOK)
		cloudFlush(t, skills.URL)
		release := holdLock(t, state)
		const exits = 600 * time.Millisecond
		time.AfterFunc(exits, release)

		took, err := flushWithin(t, 20*time.Second, flowSession)
		if err != nil {
			t.Fatalf("Flush = %v; log:\n%s", err, logText(t, state))
		}
		if took < exits {
			t.Fatalf("Flush returned after %s, before the sender released the lock at %s", took, exits)
		}
		if headers, _ := skills.seen(); len(headers) != 1 || acknowledged(t, dir) != 2 {
			t.Fatalf("Skills got %d batches, acknowledged %d; want the session sent once the lock was free", len(headers), acknowledged(t, dir))
		}
	})
}

func TestFlush_atTheDeadlineReturnsAndKeepsTheQueue(t *testing.T) {
	const bound = 400 * time.Millisecond
	cases := map[string]func(t *testing.T, state string){
		// Skills takes the batch but never answers.
		"Skills does not answer": func(t *testing.T, _ string) {
			stop := make(chan struct{})
			server := httptest.NewServer(http.HandlerFunc(func(_ http.ResponseWriter, r *http.Request) {
				select {
				case <-r.Context().Done():
				case <-stop:
				}
			}))
			// Cleanups run last first: the handler is let go before the server waits for it.
			t.Cleanup(server.Close)
			t.Cleanup(func() { close(stop) })
			cloudFlush(t, server.URL)
		},
		// A detached sender holds the lock and sends nothing, as while it backs off.
		"the detached sender holds the lock": func(t *testing.T, state string) {
			holdLock(t, state)
			cloudFlush(t, newCloudSkills(t, http.StatusOK).URL)
		},
		// Skills answers every batch with a gateway error.
		"Skills is down": func(t *testing.T, _ string) {
			cloudFlush(t, newCloudSkills(t, http.StatusBadGateway).URL)
		},
	}
	for name, setup := range cases {
		t.Run(name, func(t *testing.T) {
			state := flowEnv(t)
			dir := queueSession(t, state, flowSession, 2, false)
			setup(t, state)
			before := queueFiles(t, dir)

			took, err := flushWithin(t, bound, flowSession)
			if !errors.Is(err, context.DeadlineExceeded) {
				t.Fatalf("Flush = %v, want the deadline", err)
			}
			if !strings.Contains(err.Error(), "stays queued") || strings.Contains(err.Error(), "\n") {
				t.Fatalf("Flush error = %q, want one line that says the session stays queued", err)
			}
			if took > bound+time.Second {
				t.Fatalf("Flush returned %s after its deadline", took-bound)
			}
			if after := queueFiles(t, dir); !mapsEqual(before, after) {
				t.Fatalf("the queued session changed: before %v, after %v", keys(before), keys(after))
			}
		})
	}
}

func TestFlush_aRefusedNetworkSecretEndsTheFlushAtOnce(t *testing.T) {
	state := flowEnv(t)
	dir := queueSession(t, state, flowSession, 2, false)
	before := queueFiles(t, dir)
	skills := newCloudSkills(t, http.StatusUnauthorized)
	cloudFlush(t, skills.URL)

	took, err := flushWithin(t, 20*time.Second, flowSession)
	if err == nil || !strings.Contains(err.Error(), client.RefusedNetworkSecret(skills.host(t))) {
		t.Fatalf("Flush = %v, want the refused network secret named", err)
	}
	if took > 5*time.Second {
		t.Fatalf("Flush took %s after a refusal, want it to end at once", took)
	}
	if got := readSenderState(t, state); got["refusedFingerprint"] != "proxy:"+skills.host(t) {
		t.Fatalf("state = %v, want the refusal recorded for the detached sender", got)
	}
	if after := queueFiles(t, dir); !mapsEqual(before, after) {
		t.Fatal("the queued session changed after the refusal")
	}
}

func TestFlush_aParkedSessionEndsTheFlushAtOnce(t *testing.T) {
	state := flowEnv(t)
	dir := queueSession(t, state, flowSession, 2, false)
	skills := newCloudSkills(t, http.StatusOK)
	cloudFlush(t, skills.URL)
	writeFile(t, filepath.Join(dir, cursorFile), fmt.Sprintf(
		`{"acknowledgedSeq":0,"handoffs":{},"plans":{},"parked":{"status":422,"code":"KAY_VAL_001","at":"2026-11-20T09:00:00Z","tokenFingerprint":"proxy:%s"}}`,
		skills.host(t)))

	took, err := flushWithin(t, 20*time.Second, flowSession)
	if err == nil || !strings.Contains(err.Error(), "422 KAY_VAL_001") || !strings.Contains(err.Error(), filepath.Join(state, capture.LogFile)) {
		t.Fatalf("Flush = %v, want the refusal and the log named", err)
	}
	if took > 5*time.Second {
		t.Fatalf("Flush took %s for a parked session, want it to end at once", took)
	}
	if headers, _ := skills.seen(); len(headers) != 0 {
		t.Fatalf("Skills got %d batches of a parked session, want none", len(headers))
	}
}

// TestSessionPlanState_isSentOnlyForThePlanSnapshotSkillsAcknowledged checks that a plan text counts
// as sent only after a flush delivered that exact snapshot to Skills: not without a snapshot, queued
// but unsent before the flush, sent after it, unsent for a different text, and unsent again for a
// newer snapshot of the same text that Skills has not acknowledged.
func TestSessionPlanState_isSentOnlyForThePlanSnapshotSkillsAcknowledged(t *testing.T) {
	state := flowEnv(t)
	dir := queueSession(t, state, flowSession, 1, false)
	check := func(what, text string, wantQueued, wantSent bool) {
		t.Helper()
		queued, sent, err := SessionPlanState(flowSession, text)
		if err != nil || queued != wantQueued || sent != wantSent {
			t.Fatalf("%s: queued = %v, sent = %v, err = %v; want %v, %v", what, queued, sent, err, wantQueued, wantSent)
		}
	}
	check("without a snapshot", "# Plan v1\n", false, false)
	writeFile(t, filepath.Join(dir, "plans", sessionPlanMeta), `{"source":"PLAN_MODE"}`)
	writeFile(t, filepath.Join(dir, "plans", sessionPlanFile), "# Plan v1\n")
	check("before the flush", "# Plan v1\n", true, false)
	skills := newCloudSkills(t, http.StatusOK)
	cloudFlush(t, skills.URL)
	if _, err := flushWithin(t, 10*time.Second, flowSession); err != nil {
		t.Fatal(err)
	}
	if _, bodies := skills.seen(); len(bodies) != 1 || !strings.Contains(bodies[0], "# Plan v1") {
		t.Fatalf("Skills got %v, want one batch with the plan", bodies)
	}
	check("after the flush", "# Plan v1\n", true, true)
	check("another text", "# Plan v2\n", false, false)
	// A newer snapshot of the same text, which Skills has not acknowledged, is not sent.
	later := time.Now().Add(time.Minute)
	if err := os.Chtimes(filepath.Join(dir, "plans", sessionPlanFile), later, later); err != nil {
		t.Fatal(err)
	}
	check("a newer snapshot", "# Plan v1\n", true, false)
}

// TestFlush_sendsAnEventWithThePlanItsHookQueuedAfterIt checks that a flush waits for the session's
// lock while the record hook is halfway, with the event appended and the plan not yet written, so
// Skills gets one batch holding the event and its plan, and the plan then counts as sent.
func TestFlush_sendsAnEventWithThePlanItsHookQueuedAfterIt(t *testing.T) {
	state := flowEnv(t)
	dir := queueSession(t, state, flowSession, 0, false)
	skills := newCloudSkills(t, http.StatusOK)
	cloudFlush(t, skills.URL)
	// The test is the record hook halfway: the event is appended, the plan not yet written.
	unlock, err := capture.LockSession(dir)
	if err != nil {
		t.Fatal(err)
	}
	appendEvent(t, dir, 1)
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	done := make(chan error, 1)
	go func() { done <- Flush(ctx, flowSession) }()
	// A sender that does not wait for the lock sends the event alone in this time.
	time.Sleep(500 * time.Millisecond)
	_, early := skills.seen()
	writeFile(t, filepath.Join(dir, "plans", sessionPlanMeta), `{"source":"PLAN_MODE"}`)
	writeFile(t, filepath.Join(dir, "plans", sessionPlanFile), "# Plan v1\n")
	unlock()
	if err := <-done; err != nil {
		t.Fatalf("Flush = %v; log:\n%s", err, logText(t, state))
	}
	if len(early) != 0 {
		t.Fatalf("Skills got %v while the hook held the session's lock, want nothing", early)
	}
	_, bodies := skills.seen()
	if len(bodies) != 1 || !strings.Contains(bodies[0], `"seq":1`) || !strings.Contains(bodies[0], "# Plan v1") {
		t.Fatalf("Skills got %v, want one batch with the event and its plan", bodies)
	}
	if _, sent, err := SessionPlanState(flowSession, "# Plan v1\n"); err != nil || !sent {
		t.Fatalf("SessionPlanState: sent = %v, err = %v; want sent", sent, err)
	}
}
