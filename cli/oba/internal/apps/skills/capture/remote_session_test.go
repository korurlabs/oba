package capture

import (
	"bytes"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
	"unicode/utf8"

	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
)

const remoteSession = "55555555-aaaa-4bbb-8ccc-0000000000bb"

// recordedEvents records a SessionStart and a UserPromptSubmit of one session in a fresh checkout
// and returns the queued events.
func recordedEvents(t *testing.T) []any {
	t.Helper()
	base := t.TempDir()
	isolate(t, base, filepath.Join(base, "claude"))
	repo := filepath.Join(base, "repo")
	if err := os.MkdirAll(repo, 0o700); err != nil {
		t.Fatal(err)
	}
	gitRun(t, repo, "init", "-q", "-b", "main")
	gitRun(t, repo, "commit", "-q", "--allow-empty", "-m", "init")
	now := time.Date(2026, 11, 30, 9, 0, 0, 0, time.UTC)
	for _, in := range []map[string]any{
		{"session_id": remoteSession, "cwd": repo, "hook_event_name": "SessionStart", "source": "startup"},
		{"session_id": remoteSession, "cwd": repo, "hook_event_name": "UserPromptSubmit", "prompt": "hello"},
	} {
		var warnings bytes.Buffer
		if _, err := Record(in, "github.com/example/app", now, &warnings); err != nil {
			t.Fatalf("Record(%s) = %v; warnings: %s", in["hook_event_name"], err, warnings.String())
		}
	}
	state, err := delivery.RecorderStateDir()
	if err != nil {
		t.Fatal(err)
	}
	events := readEvents(t, filepath.Join(SessionDir(state, remoteSession), EventsFile))
	if len(events) != 2 {
		t.Fatalf("%d events queued, want 2", len(events))
	}
	return events
}

func TestRecord_theSessionStartOfASessionOnTheWebCarriesItsRemoteSessionID(t *testing.T) {
	t.Setenv(machine.EnvRemoteSessionID, "session_01AbCdEf")
	events := recordedEvents(t)
	start, _ := events[0].(map[string]any)
	if got := start["remote_session_id"]; got != "session_01AbCdEf" {
		t.Fatalf("SessionStart remote_session_id = %v, want the id of the session on the web", got)
	}
	prompt, _ := events[1].(map[string]any)
	if _, ok := prompt["remote_session_id"]; ok {
		t.Fatalf("UserPromptSubmit carries remote_session_id %v, want it on SessionStart only", prompt["remote_session_id"])
	}
}

func TestRecord_aSessionWithoutARemoteSessionIDRecordsNone(t *testing.T) {
	events := recordedEvents(t)
	for _, event := range events {
		if fields, _ := event.(map[string]any); fields != nil {
			if _, ok := fields["remote_session_id"]; ok {
				t.Fatalf("%v carries remote_session_id without %s set", fields["event"], machine.EnvRemoteSessionID)
			}
		}
	}
}

func TestRecord_anAbsurdRemoteSessionIDIsCutToTheLimit(t *testing.T) {
	t.Setenv(machine.EnvRemoteSessionID, strings.Repeat("é", remoteSessionIDLimit+100))
	events := recordedEvents(t)
	start, _ := events[0].(map[string]any)
	got, _ := start["remote_session_id"].(string)
	if want := strings.Repeat("é", remoteSessionIDLimit); got != want {
		t.Fatalf("SessionStart remote_session_id has %d characters, want the first %d", utf8.RuneCountInString(got), remoteSessionIDLimit)
	}
}
