package hook

import (
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/install"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine/machinetest"
	"github.com/korurlabs/oba-cli/internal/apps/skills/skillstest"
)

// toolsBeyondReadOnly are tools the guard refuses while it cannot vouch for the checkout's config:
// tools that run commands or start subagents, an MCP tool, and a name Claude Code may add later.
var toolsBeyondReadOnly = []string{"Bash", "Monitor", "PowerShell", "Workflow", "mcp__x__y", "SomeNewTool"}

// keptTools are read-only tools the guard lets through, and SubagentHandback, without which a
// subagent that meets the guard could not hand its report back.
var keptTools = []string{"Read", "Grep", "SubagentHandback"}

func TestPreToolUse_refusesToolsWithoutAReleaseAndCallsNoAPI(t *testing.T) {
	skills, root := skillstest.SetupDelivery(t)

	for _, tool := range toolsBeyondReadOnly {
		out, err := run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "hook_event_name": "PreToolUse", "tool_name": tool, "tool_input": map[string]any{"command": "ls"}}), "hook", "pre-tool-use")
		if err != nil || !strings.Contains(out, `"permissionDecision":"deny"`) || !strings.Contains(out, "No Skills config on this machine for") ||
			!strings.Contains(out, "Run `oba skills sync` online once.") {
			t.Fatalf("%s: out = %s, err = %v", tool, out, err)
		}
	}
	for _, tool := range keptTools {
		out, err := run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "tool_name": tool, "tool_input": map[string]any{"file_path": "x"}}), "hook", "pre-tool-use")
		if err != nil || out != "" {
			t.Fatalf("%s: out = %q, err = %v", tool, out, err)
		}
	}
	if skills.Requests.Load() != 0 {
		t.Fatalf("the hook called the API %d times", skills.Requests.Load())
	}
}

// TestPreToolUse_aCloudSessionWithoutAReleaseIsToldToStartANewSession checks that a cloud session
// whose start fetched no release is not told to run oba skills sync, which the same guard refuses,
// but to start a new session, whose start fetches the release again.
func TestPreToolUse_aCloudSessionWithoutAReleaseIsToldToStartANewSession(t *testing.T) {
	_, root := skillstest.SetupDelivery(t)
	machinetest.Cloud(t, "0.7.0\n")

	for _, tool := range toolsBeyondReadOnly {
		out, err := run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "hook_event_name": "PreToolUse", "tool_name": tool, "tool_input": map[string]any{"command": "oba skills sync"}}), "hook", "pre-tool-use")

		if err != nil || !strings.Contains(out, `"permissionDecision":"deny"`) || !strings.Contains(out, "the session start could not fetch it from Skills. Start a new session.") ||
			strings.Contains(out, "oba skills sync") {
			t.Fatalf("%s: out = %s, err = %v", tool, out, err)
		}
	}
	for _, tool := range keptTools {
		out, err := run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "tool_name": tool, "tool_input": map[string]any{"file_path": "x"}}), "hook", "pre-tool-use")
		if err != nil || out != "" {
			t.Fatalf("%s: out = %q, err = %v", tool, out, err)
		}
	}
}

// TestSessionStartBudget_endsBeforeClaudeCodeCancelsTheHook checks the budget of the whole session
// start against the timeout the managed drop-in gives the hook, past which Claude Code cancels it
// and discards its answer.
func TestSessionStartBudget_endsBeforeClaudeCodeCancelsTheHook(t *testing.T) {
	data, err := install.RenderManaged("/opt/oba/oba")
	if err != nil {
		t.Fatal(err)
	}
	var dropIn struct {
		Hooks map[string][]struct {
			Hooks []struct {
				Command string `json:"command"`
				Timeout int    `json:"timeout"`
			} `json:"hooks"`
		} `json:"hooks"`
	}
	if err := json.Unmarshal(data, &dropIn); err != nil {
		t.Fatal(err)
	}
	var timeout time.Duration
	for _, group := range dropIn.Hooks["SessionStart"] {
		for _, hook := range group.Hooks {
			if strings.HasSuffix(hook.Command, " session-start") {
				timeout = time.Duration(hook.Timeout) * time.Second
			}
		}
	}
	if sessionStartBudget <= 0 || sessionStartBudget >= timeout {
		t.Fatalf("budget %s, hook timeout %s; want the budget below the timeout", sessionStartBudget, timeout)
	}
}

func TestPreToolUse_refusesAnEditOfADeliveredConventionDoc(t *testing.T) {
	skills, root := skillstest.SetupDelivery(t)
	doc := "docs/private/conventions/backend/32-soft-delete-convention.md"
	skills.Publish(t, 1, map[string]string{"AGENTS.md": "rules v1\n", doc: "# Soft delete\n"}, "AGENTS.md")
	if out, err := run(t, "", "sync"); err != nil || !strings.Contains(out, "config release 1 (FRESH)") {
		t.Fatalf("sync: %s, %v", out, err)
	}

	out, err := run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "tool_name": "Edit", "tool_input": map[string]any{"file_path": filepath.Join(root, filepath.FromSlash(doc))}}), "hook", "pre-tool-use")
	if err != nil || !strings.Contains(out, `"permissionDecision":"deny"`) || !strings.Contains(out, "oba skills propose") {
		t.Fatalf("edit of a delivered doc: %s, %v", out, err)
	}
	out, err = run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "tool_name": "Write", "tool_input": map[string]any{"file_path": filepath.Join(root, "docs", "private", "projects", "notes.md")}}), "hook", "pre-tool-use")
	if err != nil || out != "" {
		t.Fatalf("edit of an undelivered doc: %q, %v", out, err)
	}
}

func TestPreToolUse_refusesAnEditOfADeliveredProjectAgentsFile(t *testing.T) {
	skills, root := skillstest.SetupDelivery(t)
	skills.Publish(t, 1, map[string]string{"AGENTS.md": "rules v1\n", "projects/kagi/AGENTS.md": "# Kagi\n"}, "AGENTS.md")
	if out, err := run(t, "", "sync"); err != nil || !strings.Contains(out, "config release 1 (FRESH)") {
		t.Fatalf("sync: %s, %v", out, err)
	}

	out, err := run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "tool_name": "Write", "tool_input": map[string]any{"file_path": filepath.Join(root, "projects", "kagi", "AGENTS.md")}}), "hook", "pre-tool-use")
	if err != nil || !strings.Contains(out, `"permissionDecision":"deny"`) || !strings.Contains(out, "oba skills propose") {
		t.Fatalf("edit of a delivered project AGENTS.md: %s, %v", out, err)
	}
	out, err = run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "tool_name": "Write", "tool_input": map[string]any{"file_path": filepath.Join(root, "projects", "kagi", "operator", "AGENTS.md")}}), "hook", "pre-tool-use")
	if err != nil || out != "" {
		t.Fatalf("edit of a nested AGENTS.md that stays in git: %q, %v", out, err)
	}
}

func TestSessionStart_warnsWhenStartedBelowTheCheckoutRoot(t *testing.T) {
	skills, root := skillstest.SetupDelivery(t)
	skills.Publish(t, 1, map[string]string{"AGENTS.md": "rules v1\n", ".agents/skills/demo/SKILL.md": "skill v1\n"}, "AGENTS.md")
	sub := filepath.Join(root, "projects", "kagi")
	if err := os.MkdirAll(sub, 0o750); err != nil {
		t.Fatal(err)
	}

	out, err := run(t, skillstest.HookEvent(t, map[string]any{"cwd": sub, "session_id": "sess-1", "source": "startup"}), "hook", "session-start")
	want := "Warning: this session started in projects/kagi, below the checkout root " + root
	if err != nil || !strings.Contains(out, want) || !strings.Contains(out, "Ask the user to restart Claude Code in "+root) {
		t.Fatalf("session below the root: %s, %v", out, err)
	}
	out, err = run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "session_id": "sess-2", "source": "startup"}), "hook", "session-start")
	if err != nil || !strings.Contains(out, `"additionalContext":"Skills config.`) || strings.Contains(out, "Warning:") {
		t.Fatalf("session at the root: %s, %v", out, err)
	}
}

func TestSessionStart_launchedOfflineSaysSkillsIsUnreachable(t *testing.T) {
	skills, root := skillstest.SetupDelivery(t)
	skills.Publish(t, 1, map[string]string{"AGENTS.md": "rules v1\n", ".agents/skills/demo/SKILL.md": "skill v1\n"}, "AGENTS.md")
	if out, err := run(t, "", "sync"); err != nil {
		t.Fatalf("sync: %s, %v", out, err)
	}
	t.Setenv(delivery.EnvLaunched, "1")
	t.Setenv(delivery.EnvCheckout, root)
	t.Setenv(delivery.EnvRelease, "1")
	t.Setenv(delivery.EnvReleaseState, "CACHED")
	// The launcher puts the reason on one line (see TestOfflineReason_isOneShortNonEmptyLine).
	t.Setenv(delivery.EnvOffline, "dial tcp 127.0.0.1:1: connection refused")

	out, err := run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "session_id": "sess-1", "source": "startup"}), "hook", "session-start")

	want := "Skills is unreachable; this session runs on config release 1 of 2026-10-24T10:00:00.000Z. (dial tcp 127.0.0.1:1: connection refused)"
	if err != nil || !strings.Contains(out, want) {
		t.Fatalf("launched offline session start: %s, %v", out, err)
	}

	t.Setenv(delivery.EnvOffline, "")
	out, err = run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "session_id": "sess-2", "source": "startup"}), "hook", "session-start")
	if err != nil || strings.Contains(out, "unreachable") {
		t.Fatalf("launched online session start: %s, %v", out, err)
	}
}

func TestSessionStart_launchedSignedOutOfKagiDoesNotCallSkillsUnreachable(t *testing.T) {
	skills, root := skillstest.SetupDelivery(t)
	skills.Publish(t, 1, map[string]string{"AGENTS.md": "rules v1\n"}, "AGENTS.md")
	if out, err := run(t, "", "sync"); err != nil {
		t.Fatalf("sync: %s, %v", out, err)
	}
	t.Setenv(delivery.EnvLaunched, "1")
	t.Setenv(delivery.EnvCheckout, root)
	t.Setenv(delivery.EnvRelease, "1")
	t.Setenv(delivery.EnvReleaseState, "CACHED")
	t.Setenv(delivery.EnvOffline, machine.ErrKagiSignedOut.Error())

	out, err := run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "session_id": "sess-1", "source": "startup"}), "hook", "session-start")

	want := delivery.SignedOutLine(1, "2026-10-24T10:00:00.000Z")
	if err != nil || !strings.Contains(out, want) || strings.Contains(out, "unreachable") {
		t.Fatalf("launched signed out session start: %s, %v; want %q", out, err, want)
	}
}

func TestSessionStart_aTrackedPathInANewerReleaseRegistersTheSessionOnTheActiveOne(t *testing.T) {
	skills, root := skillstest.SetupDelivery(t)
	files := map[string]string{"AGENTS.md": "rules v1\n", ".agents/skills/demo/SKILL.md": "skill v1\n"}
	skills.Publish(t, 1, files, "AGENTS.md")
	if out, err := run(t, "", "sync"); err != nil {
		t.Fatalf("sync: %s, %v", out, err)
	}
	// A branch from before Skills delivered the team conventions still tracks them.
	team := filepath.Join(root, "docs", "private", "conventions", "team.md")
	if err := os.MkdirAll(filepath.Dir(team), 0o750); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(team, []byte("ours\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	skillstest.Git(t, root, "add", "--", "docs/private/conventions/team.md")
	skillstest.Git(t, root, "-c", "user.name=Test", "-c", "user.email=test@example.com", "commit", "-q", "-m", "team")
	files["docs/private/conventions/team.md"] = "team\n"
	skills.Publish(t, 2, files, "AGENTS.md")

	out, err := run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "session_id": "sess-1", "source": "startup"}), "hook", "session-start")

	if err != nil {
		t.Fatalf("session start: %s, %v", out, err)
	}
	for _, want := range []string{"config release 1 (", "Warning: release 2 was not placed", "git rm --cached -- docs/private/conventions/team.md"} {
		if !strings.Contains(out, want) {
			t.Fatalf("session start lacks %q: %s", want, out)
		}
	}
	if data, err := os.ReadFile(team); err != nil || string(data) != "ours\n" {
		t.Fatalf("team.md = %q, %v", data, err)
	}
	data, err := os.ReadFile(filepath.Join(root, ".skills", "sessions", "sess-1.json"))
	if err != nil {
		t.Fatalf("the session was not registered: %v", err)
	}
	var session delivery.Session
	if err := json.Unmarshal(data, &session); err != nil {
		t.Fatal(err)
	}
	if session.Release != 1 || session.State == delivery.StateUnverified || session.DeliveredBy != delivery.DeliveredByHook {
		t.Fatalf("registered session = %+v", session)
	}
}
