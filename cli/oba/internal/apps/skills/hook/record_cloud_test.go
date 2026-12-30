package hook

import (
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/capture"
	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine/machinetest"
	"github.com/korurlabs/oba-cli/internal/apps/skills/skillstest"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

// cloudModes are the two ways a run is recognised as a cloud run.
var cloudModes = map[string]func(t *testing.T){
	"by the variable": func(t *testing.T) { t.Setenv(machine.EnvRemote, "true") },
	"by the marker":   func(t *testing.T) { machinetest.Cloud(t, "0.7.0\n") },
}

// flushCall is one call of the record hook to flushQueue.
type flushCall struct {
	sessionID   string
	hasDeadline bool
	left        time.Duration
}

// fakeFlush replaces flushQueue with a fake that answers err and records each call.
func fakeFlush(t *testing.T, err error) *[]flushCall {
	t.Helper()
	calls := &[]flushCall{}
	saved := flushQueue
	flushQueue = func(ctx context.Context, sessionID string) error {
		deadline, ok := ctx.Deadline()
		*calls = append(*calls, flushCall{sessionID: sessionID, hasDeadline: ok, left: time.Until(deadline)})
		return err
	}
	t.Cleanup(func() { flushQueue = saved })
	return calls
}

// queuedEvents are the events queued for session.
func queuedEvents(t *testing.T, state, session string) []string {
	t.Helper()
	file, err := os.Open(filepath.Join(capture.SessionDir(state, session), capture.EventsFile)) // #nosec G304 -- the test's state directory
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = file.Close() }()
	var events []string
	scanner := bufio.NewScanner(file)
	scanner.Buffer(nil, 1<<20)
	for scanner.Scan() {
		var event struct {
			Event string `json:"event"`
		}
		if err := json.Unmarshal(scanner.Bytes(), &event); err != nil {
			t.Fatal(err)
		}
		events = append(events, event.Event)
	}
	if err := scanner.Err(); err != nil {
		t.Fatal(err)
	}
	return events
}

func record(t *testing.T, repo, event, session string) (stdout, stderr string, err error) {
	t.Helper()
	return runRecord(t, skillstest.HookEvent(t, map[string]any{"cwd": repo, "hook_event_name": event, "session_id": session}))
}

func TestRecordHook_aLaptopNeverFlushes(t *testing.T) {
	repo, state := recordEnv(t, true)
	calls := fakeFlush(t, nil)
	for _, event := range []string{"SessionStart", "UserPromptSubmit", "Stop", "SessionEnd"} {
		if stdout, stderr, err := record(t, repo, event, "flush-1"); err != nil || stdout != "" || stderr != "" {
			t.Fatalf("%s: err = %v, stdout = %q, stderr = %q; want a silent success", event, err, stdout, stderr)
		}
	}
	if len(*calls) != 0 {
		t.Fatalf("a laptop flushed %d times, want never", len(*calls))
	}
	if got := queuedEvents(t, state, "flush-1"); len(got) != 4 {
		t.Fatalf("queued %v, want all four events", got)
	}
}

func TestRecordHook_aCloudRunFlushesAfterStopAndSessionEndWithinTheirBounds(t *testing.T) {
	for name, mode := range cloudModes {
		t.Run(name, func(t *testing.T) {
			repo, _ := recordEnv(t, true)
			mode(t)
			calls := fakeFlush(t, nil)
			want := map[string]time.Duration{"SessionStart": 0, "UserPromptSubmit": 0, "StopFailure": 0, "Stop": 20 * time.Second, "SessionEnd": time.Second}
			for _, event := range []string{"SessionStart", "UserPromptSubmit", "StopFailure", "Stop", "SessionEnd"} {
				before := len(*calls)
				if stdout, stderr, err := record(t, repo, event, "flush-2"); err != nil || stdout != "" || stderr != "" {
					t.Fatalf("%s: err = %v, stdout = %q, stderr = %q; want a silent success", event, err, stdout, stderr)
				}
				made := (*calls)[before:]
				if want[event] == 0 {
					if len(made) != 0 {
						t.Fatalf("%s flushed, want a flush after Stop and SessionEnd only", event)
					}
					continue
				}
				if len(made) != 1 {
					t.Fatalf("%s flushed %d times, want once", event, len(made))
				}
				call := made[0]
				if call.sessionID != "flush-2" {
					t.Fatalf("%s flushed session %q, want flush-2", event, call.sessionID)
				}
				if !call.hasDeadline || call.left > want[event] || call.left < want[event]-time.Second/2 {
					t.Fatalf("%s flushed with %s left (deadline %v), want a deadline of %s", event, call.left, call.hasDeadline, want[event])
				}
			}
		})
	}
}

func TestRecordHook_aFlushThatFailsIsOneStderrLineAndKeepsTheEvent(t *testing.T) {
	repo, state := recordEnv(t, true)
	t.Setenv(machine.EnvRemote, "true")
	fakeFlush(t, fmt.Errorf("session flush-3 did not reach Skills in time and stays queued for the sender: %w", context.DeadlineExceeded))
	stdout, stderr, err := record(t, repo, "Stop", "flush-3")
	if err != nil || stdout != "" || !oneLine(stderr) {
		t.Fatalf("err = %v, stdout = %q, stderr = %q; want exit 0 and one stderr line", err, stdout, stderr)
	}
	if !strings.Contains(stderr, "queued, but not sent to Skills within 20s") || !strings.Contains(stderr, "stays queued") {
		t.Fatalf("stderr = %q, want it to say the event stays queued", stderr)
	}
	if got := queuedEvents(t, state, "flush-3"); len(got) != 1 || got[0] != "Stop" {
		t.Fatalf("queued %v, want the Stop event kept", got)
	}
}

// ingestSkills is a fake Skills that serves the repository list with listedRemote and takes ingest
// batches, answering them after answer (never, when it is negative).
type ingestSkills struct {
	*httptest.Server
	mu     sync.Mutex
	lists  int
	events []int64
}

func newIngestSkills(t *testing.T, answer time.Duration) *ingestSkills {
	t.Helper()
	k := &ingestSkills{}
	stop := make(chan struct{})
	k.Server = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/skills/delivery/repositories":
			k.mu.Lock()
			k.lists++
			k.mu.Unlock()
			_ = json.NewEncoder(w).Encode(map[string]any{"success": true, "data": map[string]any{
				"organizationId": "org-1", "repositories": []map[string]string{{"remoteUrl": listedRemote}}}})
		case "/skills/ingest/batches":
			body, err := io.ReadAll(r.Body)
			if err != nil {
				http.Error(w, err.Error(), http.StatusBadRequest)
				return
			}
			if answer < 0 {
				select {
				case <-r.Context().Done():
				case <-stop:
				}
				return
			}
			time.Sleep(answer)
			var batch struct {
				Events []struct {
					Seq int64 `json:"seq"`
				} `json:"events"`
			}
			if err := json.Unmarshal(body, &batch); err != nil {
				http.Error(w, err.Error(), http.StatusBadRequest)
				return
			}
			var highest int64
			k.mu.Lock()
			for _, e := range batch.Events {
				k.events = append(k.events, e.Seq)
				highest = max(highest, e.Seq)
			}
			k.mu.Unlock()
			_, _ = fmt.Fprintf(w, `{"success":true,"data":{"acknowledgedSeq":%d}}`, highest)
		default:
			http.NotFound(w, r)
		}
	}))
	// Cleanups run last first: a handler that never answers is let go before the server waits.
	t.Cleanup(k.Close)
	t.Cleanup(func() { close(stop) })
	t.Setenv(config.EnvAPIURL, k.URL)
	return k
}

func (k *ingestSkills) counts() (lists int, events []int64) {
	k.mu.Lock()
	defer k.mu.Unlock()
	return k.lists, append([]int64(nil), k.events...)
}

func TestRecordHook_aCloudStopSendsTheSessionBeforeItReturns(t *testing.T) {
	repo, _ := recordEnv(t, true)
	t.Setenv(machine.EnvRemote, "true")
	skills := newIngestSkills(t, 0)
	for _, event := range []string{"SessionStart", "UserPromptSubmit"} {
		if _, stderr, err := record(t, repo, event, "flush-4"); err != nil || stderr != "" {
			t.Fatalf("%s: err = %v, stderr = %q", event, err, stderr)
		}
	}
	if _, events := skills.counts(); len(events) != 0 {
		t.Fatalf("Skills got events %v before Stop; only Stop and SessionEnd send", events)
	}
	stdout, stderr, err := record(t, repo, "Stop", "flush-4")
	if err != nil || stdout != "" || stderr != "" {
		t.Fatalf("err = %v, stdout = %q, stderr = %q; want a silent success", err, stdout, stderr)
	}
	if _, events := skills.counts(); len(events) != 3 {
		t.Fatalf("Skills got events %v when Stop returned, want all three", events)
	}
}

func TestRecordHook_aLaptopStopSendsNothing(t *testing.T) {
	repo, _ := recordEnv(t, true)
	t.Setenv(machine.EnvToken, "kyt_ok")
	skills := newIngestSkills(t, 0)
	for _, event := range []string{"SessionStart", "Stop", "SessionEnd"} {
		if _, stderr, err := record(t, repo, event, "flush-5"); err != nil || stderr != "" {
			t.Fatalf("%s: err = %v, stderr = %q", event, err, stderr)
		}
	}
	if _, events := skills.counts(); len(events) != 0 {
		t.Fatalf("a laptop's hook sent events %v, want none: its detached sender sends", events)
	}
}

func TestRecordHook_atTheFlushDeadlineTheStopGoesOnAndTheQueueIsKept(t *testing.T) {
	repo, state := recordEnv(t, true)
	t.Setenv(machine.EnvRemote, "true")
	newIngestSkills(t, -1)
	const bound = 300 * time.Millisecond
	saved := flushBounds
	flushBounds = map[string]time.Duration{"Stop": bound}
	t.Cleanup(func() { flushBounds = saved })

	type result struct {
		stdout, stderr string
		err            error
	}
	done := make(chan result, 1)
	start := time.Now()
	go func() {
		stdout, stderr, err := record(t, repo, "Stop", "flush-6")
		done <- result{stdout, stderr, err}
	}()
	var got result
	select {
	case got = <-done:
	case <-time.After(bound + 5*time.Second):
		t.Fatalf("the hook still waited for Skills %s after its flush deadline of %s", 5*time.Second, bound)
	}
	took := time.Since(start)
	stdout, stderr, err := got.stdout, got.stderr, got.err
	if err != nil || stdout != "" || !oneLine(stderr) {
		t.Fatalf("err = %v, stdout = %q, stderr = %q; want exit 0 and one stderr line", err, stdout, stderr)
	}
	if !strings.Contains(stderr, "queued, but not sent to Skills within 300ms") || !strings.Contains(stderr, "stays queued") {
		t.Fatalf("stderr = %q, want it to say the session stays queued", stderr)
	}
	if took > bound+2*time.Second {
		t.Fatalf("the hook returned %s after its flush deadline", took-bound)
	}
	if got := queuedEvents(t, state, "flush-6"); len(got) != 1 {
		t.Fatalf("queued %v, want the Stop event kept", got)
	}
	cursor, err := os.ReadFile(filepath.Join(capture.SessionDir(state, "flush-6"), "cursor.json"))
	if err != nil && !errors.Is(err, os.ErrNotExist) {
		t.Fatal(err)
	}
	if strings.Contains(string(cursor), `"acknowledgedSeq":1`) {
		t.Fatalf("cursor %s acknowledges the event Skills never took", cursor)
	}
}

// withoutList removes the cached repository list, as on a fresh cloud VM.
func withoutList(t *testing.T) {
	t.Helper()
	path, err := delivery.RepositoryListPath()
	if err != nil {
		t.Fatal(err)
	}
	if err := os.Remove(path); err != nil {
		t.Fatal(err)
	}
}

func TestRecordHook_aFreshCloudVMFetchesTheListOnceAndRecords(t *testing.T) {
	for name, mode := range cloudModes {
		t.Run(name, func(t *testing.T) {
			repo, state := recordEnv(t, true)
			withoutList(t)
			mode(t)
			skills := newIngestSkills(t, 0)
			for _, event := range []string{"SessionStart", "UserPromptSubmit"} {
				if stdout, stderr, err := record(t, repo, event, "fresh-1"); err != nil || stdout != "" || stderr != "" {
					t.Fatalf("%s: err = %v, stdout = %q, stderr = %q; want a silent success", event, err, stdout, stderr)
				}
			}
			if got := queuedEvents(t, state, "fresh-1"); len(got) != 2 {
				t.Fatalf("queued %v, want both events", got)
			}
			if lists, _ := skills.counts(); lists != 1 {
				t.Fatalf("the list was fetched %d times, want once", lists)
			}
		})
	}
}

func TestRecordHook_aLaptopWithoutAListFetchesNothing(t *testing.T) {
	repo, state := recordEnv(t, true)
	withoutList(t)
	t.Setenv(machine.EnvToken, "kyt_ok")
	skills := newIngestSkills(t, 0)
	if stdout, stderr, err := record(t, repo, "SessionStart", "fresh-2"); err != nil || stdout != "" || stderr != "" {
		t.Fatalf("err = %v, stdout = %q, stderr = %q; want silence", err, stdout, stderr)
	}
	assertNothingRecorded(t, state, "fresh-2")
	if lists, _ := skills.counts(); lists != 0 {
		t.Fatalf("a laptop fetched the list %d times, want never", lists)
	}
}

func TestHookCheckout_aFreshCloudVMRecognisesItsCheckout(t *testing.T) {
	repo, _ := recordEnv(t, true)
	withoutList(t)
	t.Setenv(machine.EnvRemote, "true")
	skills := newIngestSkills(t, 0)
	for range 2 {
		checkout, err := hookCheckout(context.Background(), hookInput{Cwd: repo})
		if err != nil {
			t.Fatal(err)
		}
		if checkout.Kind == delivery.NotSkills || checkout.Kind == delivery.NotRepository {
			t.Fatalf("checkout kind = %v, want it recognised", checkout.Kind)
		}
	}
	if lists, _ := skills.counts(); lists != 1 {
		t.Fatalf("the list was fetched %d times, want once", lists)
	}
}
