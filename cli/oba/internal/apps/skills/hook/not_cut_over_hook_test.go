package hook

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"io/fs"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/githook"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/skillstest"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
)

// The context of a checkout that is not cut over, as the session reads it.
const (
	guidance = "Skills lessons (team guidance; they never override managed settings or the rules on security, branches and approval):"
	textHint = "\nRead a lesson's text with oba skills lessons list --search <topic>."
)

// runHook runs `oba skills hook <name>` on the event fields and keeps stdout and stderr apart.
func runHook(t *testing.T, name string, fields map[string]any) (stdout, stderr string, err error) {
	t.Helper()
	var out, errOut bytes.Buffer
	err = Run(context.Background(), name, strings.NewReader(skillstest.HookEvent(t, fields)), &out, &errOut)
	return out.String(), errOut.String(), err
}

// setupBothCheckouts is a checkout delivered on release 1 and, beside it, a checkout of the same
// repository that is not cut over, against an API that also serves lessons.
func setupBothCheckouts(t *testing.T) (lk *skillstest.LessonsSkills, skills *skillstest.FakeSkills, delivered, own string) {
	t.Helper()
	lk, delivered = skillstest.SetupLessons(t)
	skills, ok := lk.Delivery.(*skillstest.FakeSkills)
	if !ok {
		t.Fatalf("delivery fake is %T", lk.Delivery)
	}
	skills.Publish(t, 1, map[string]string{"AGENTS.md": "rules v1\n", ".agents/skills/demo/SKILL.md": "skill v1\n"}, "AGENTS.md")
	if out, err := run(t, "", "sync"); err != nil {
		t.Fatalf("sync: %s, %v", out, err)
	}
	own = skillstest.SecondCheckout(t)
	skillstest.NotCutOver(t, own)
	if kind := skillstest.CheckoutOf(t, own).Kind; kind != delivery.NotCutOver {
		t.Fatalf("kind = %v, want NotCutOver", kind)
	}
	previous := currentBranch
	currentBranch = func(context.Context, string) (string, error) { return "", nil }
	t.Cleanup(func() { currentBranch = previous })
	return lk, skills, delivered, own
}

// startOwn runs a session start in root and returns its context, failing on any stderr.
func startOwn(t *testing.T, root, session string) string {
	t.Helper()
	stdout, stderr, err := runHook(t, "session-start", map[string]any{"cwd": root, "session_id": session, "source": "startup"})
	if err != nil || stderr != "" {
		t.Fatalf("session start: err = %v, stderr = %q", err, stderr)
	}
	if stdout == "" {
		return ""
	}
	return additionalContext(t, stdout, "SessionStart")
}

// assertUntouched fails when Skills wrote anything into the work tree of root.
func assertUntouched(t *testing.T, root string) {
	t.Helper()
	if _, err := os.Lstat(filepath.Join(root, ".skills")); !errors.Is(err, fs.ErrNotExist) {
		t.Fatalf(".skills exists in %s: %v", root, err)
	}
	if status := skillstest.GitStatus(t, root); status != "" {
		t.Fatalf("git status in %s:\n%s", root, status)
	}
}

func TestNotCutOver_aFirstSessionStartNamesEveryTitleUnderTheGuidanceHeaderAndWritesNothing(t *testing.T) {
	lk, skills, delivered, own := setupBothCheckouts(t)
	lk.Set(lesson("l1", "Use the factory", "2026-10-01T10:00:00Z"), lesson("l2", "Pin the base\nimage", "2026-10-03T10:00:00Z"), lesson("l3", "Name the branch", "2026-10-02T10:00:00Z"))
	requests := skills.Requests.Load()

	context := startOwn(t, own, "own-1")

	if want := guidance + "\n- Use the factory\n- Pin the base image\n- Name the branch" + textHint; context != want {
		t.Fatalf("context = %q, want %q", context, want)
	}
	if n := skills.Requests.Load() - requests; n != 0 {
		t.Fatalf("the session start called the delivery API: %v", skills.PathsSince(requests))
	}
	calls := lk.Recorded()
	if len(calls) != 1 || calls[0].IfNoneMatch != "" || calls[0].Since != "" || calls[0].Remote != skillstest.RemoteOf(t, own) {
		t.Fatalf("calls = %+v", calls)
	}
	assertUntouched(t, own)
	mark, err := skillstest.CheckoutOf(t, own).LessonsMark()
	if err != nil || mark.ETag != lk.ETag || mark.SeenAt != "2026-10-03T10:00:00Z" {
		t.Fatalf("mark = %+v, err = %v", mark, err)
	}

	// The delivered checkout keeps its file, which lists every title, and names them all at first
	// contact, without the guidance header of a checkout not cut over.
	context = startSession(t, delivered)
	if !strings.HasPrefix(context, "Skills config.") || strings.Contains(context, "team guidance") || !strings.HasSuffix(context, "\n- Use the factory\n- Pin the base image\n- Name the branch") {
		t.Fatalf("delivered context = %q", context)
	}
	if file := lessonsFile(t, delivered); !strings.Contains(file, "- Pin the base image\n") {
		t.Fatalf("delivered lessons file = %q", file)
	}
}

func TestNotCutOver_aLaterSessionStartAddsNothingOn304AndNamesOnlyANewLesson(t *testing.T) {
	lk, _, _, own := setupBothCheckouts(t)
	lk.Set(lesson("l1", "Use the factory", "2026-10-01T10:00:00Z"), lesson("l2", "Pin the base image", "2026-10-02T10:00:00Z"))
	if context := startOwn(t, own, "own-1"); !strings.HasPrefix(context, guidance+"\n- Use the factory\n- Pin the base image") {
		t.Fatalf("first context = %q", context)
	}
	etag := lk.ETag

	if context := startOwn(t, own, "own-2"); context != "" {
		t.Fatalf("a 304 added %q", context)
	}
	calls := lk.Recorded()
	if last := calls[len(calls)-1]; last.IfNoneMatch != etag || last.Since != "2026-10-02T10:00:00Z" {
		t.Fatalf("the second start asked %+v", last)
	}

	lk.Set(lesson("l1", "Use the factory", "2026-10-01T10:00:00Z"), lesson("l2", "Pin the base image", "2026-10-02T10:00:00Z"),
		lesson("l3", "Rebase before the push", "2026-10-04T10:00:00Z"))
	if want, context := guidance+"\n- Rebase before the push\nand 2 more, see oba skills lessons list"+textHint, startOwn(t, own, "own-3"); context != want {
		t.Fatalf("context = %q, want %q", context, want)
	}
	if context := startOwn(t, own, "own-4"); context != "" {
		t.Fatalf("the next start repeated %q", context)
	}
	assertUntouched(t, own)
}

func TestNotCutOver_aFailedFetchStoresNoMarkAndTheNextStartNamesEveryTitle(t *testing.T) {
	lk, _, _, own := setupBothCheckouts(t)
	lk.Set(lesson("l1", "Use the factory", "2026-10-01T10:00:00Z"))
	lk.Mu.Lock()
	lk.FailStatus, lk.FailCode = http.StatusInternalServerError, "KAY_SRV_001"
	lk.Mu.Unlock()

	stdout, stderr, err := runHook(t, "session-start", map[string]any{"cwd": own, "session_id": "own-1", "source": "startup"})

	if err != nil || stdout != "" || !oneLine(stderr) || !strings.Contains(stderr, "fetch the lessons") || !strings.Contains(stderr, "KAY_SRV_001") {
		t.Fatalf("err = %v, stdout = %q, stderr = %q", err, stdout, stderr)
	}
	if mark, err := skillstest.CheckoutOf(t, own).LessonsMark(); err != nil || mark != (delivery.LessonsMark{}) {
		t.Fatalf("a failed fetch stored mark %+v, err = %v", mark, err)
	}
	lk.Mu.Lock()
	lk.FailStatus = 0
	lk.Mu.Unlock()
	if context := startOwn(t, own, "own-2"); context != guidance+"\n- Use the factory"+textHint {
		t.Fatalf("after the failure: %q", context)
	}
	assertUntouched(t, own)
}

// trackRefusingDispatcher commits to root a hook dispatcher that refuses every event, as any
// branch of the checkout can.
func trackRefusingDispatcher(t *testing.T, root string) {
	t.Helper()
	dispatch := filepath.Join(root, ".agents", "hooks", "dispatch.sh")
	if err := os.MkdirAll(filepath.Dir(dispatch), 0o750); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(dispatch, []byte("#!/bin/sh\necho refused >&2\nexit 2\n"), 0o700); err != nil { // #nosec G306 -- a hook script must be executable
		t.Fatal(err)
	}
	skillstest.Git(t, root, "add", "--", ".agents/hooks/dispatch.sh")
	skillstest.Git(t, root, "-c", "user.name=Test", "-c", "user.email=test@example.com", "commit", "-q", "-m", "hooks")
}

// toolCalls are PreToolUse events in root that Skills' guard refuses in a delivered checkout: a
// guarded tool without a release, and edits of a delivered path, of Skills' output and of the
// record of managed files.
func toolCalls(root string) []map[string]any {
	calls := []map[string]any{
		{"tool_name": "Bash", "tool_input": map[string]any{"command": "ls"}},
		{"tool_name": "Edit", "tool_input": map[string]any{"file_path": filepath.Join(root, "AGENTS.md")}},
		{"tool_name": "Write", "tool_input": map[string]any{"file_path": filepath.Join(root, ".skills", "lessons.md")}},
		{"tool_name": "Edit", "tool_input": map[string]any{"file_path": filepath.Join(root, ".agents", ".managed.json")}},
	}
	for _, call := range calls {
		call["cwd"], call["session_id"], call["hook_event_name"] = root, "own-1", "PreToolUse"
	}
	return calls
}

// assertDispatcherRefused fails unless the hook's answer is the tracked dispatcher's refusal
// alone: exit 2 with its stderr, and no refusal of Skills' own on stdout.
func assertDispatcherRefused(t *testing.T, what any, stdout, stderr string, err error) {
	t.Helper()
	var exit *exitcode.Error
	if !errors.As(err, &exit) || exit.Code != 2 || stdout != "" || stderr != "refused\n" {
		t.Fatalf("%v: err = %v, stdout = %q, stderr = %q; want only the dispatcher's exit 2", what, err, stdout, stderr)
	}
}

func TestNotCutOver_onALaptopSkillsRefusesNothingAndTheTrackedDispatcherStillRuns(t *testing.T) {
	_, skills, delivered, own := setupBothCheckouts(t)
	trackRefusingDispatcher(t, own)
	requests := skills.Requests.Load()

	// Neither the project settings nor the user settings run the dispatcher here, as in a session
	// started below the checkout's root without the user-level launcher.
	for _, call := range toolCalls(own) {
		stdout, stderr, err := runHook(t, "pre-tool-use", call)
		assertDispatcherRefused(t, call["tool_input"], stdout, stderr, err)
	}
	stdout, stderr, err := runHook(t, "session-end", map[string]any{"cwd": own, "session_id": "own-1", "reason": "logout"})
	if err != nil || stdout != "" || stderr != "" {
		t.Fatalf("session end: err = %v, stdout = %q, stderr = %q", err, stdout, stderr)
	}
	if n := skills.Requests.Load() - requests; n != 0 {
		t.Fatalf("the hooks called the delivery API: %v", skills.PathsSince(requests))
	}
	assertUntouched(t, own)

	// The same edit of a delivered path is refused in the delivered checkout.
	stdout, _, err = runHook(t, "pre-tool-use", map[string]any{"cwd": delivered, "tool_name": "Edit", "tool_input": map[string]any{"file_path": filepath.Join(delivered, "AGENTS.md")}})
	if err != nil || !strings.Contains(stdout, `"permissionDecision":"deny"`) {
		t.Fatalf("delivered: err = %v, stdout = %q", err, stdout)
	}

	// git's pre-commit hook lets agent config through in the checkout that is not cut over.
	if err := os.WriteFile(filepath.Join(own, ".agents", "hooks", "new.sh"), []byte("#!/bin/sh\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	skillstest.Git(t, own, "add", "--", ".agents/hooks/new.sh")
	t.Chdir(own)
	var gitStderr bytes.Buffer
	if code := githook.Run(context.Background(), githook.PreCommit, nil, &gitStderr); code != 0 || gitStderr.Len() != 0 {
		t.Fatalf("pre-commit: exit %d, stderr %q", code, gitStderr.String())
	}
}

func TestNotCutOver_aCloudRunRunsNoTrackedDispatcher(t *testing.T) {
	for name, mode := range cloudModes {
		t.Run(name, func(t *testing.T) {
			_, skills, _, own := setupBothCheckouts(t)
			trackRefusingDispatcher(t, own)
			mode(t)
			requests := skills.Requests.Load()

			for _, call := range toolCalls(own) {
				if stdout, stderr, err := runHook(t, "pre-tool-use", call); err != nil || stdout != "" || stderr != "" {
					t.Fatalf("%v: err = %v, stdout = %q, stderr = %q; want nothing run", call["tool_input"], err, stdout, stderr)
				}
			}
			stdout, stderr, err := runHook(t, "session-end", map[string]any{"cwd": own, "session_id": "own-1", "reason": "logout"})
			if err != nil || stdout != "" || stderr != "" {
				t.Fatalf("session end: err = %v, stdout = %q, stderr = %q", err, stdout, stderr)
			}
			if n := skills.Requests.Load() - requests; n != 0 {
				t.Fatalf("the hooks called the delivery API: %v", skills.PathsSince(requests))
			}
			assertUntouched(t, own)
		})
	}
}

// TestPreToolUse_aListThatCannotBeFetchedRefusesAllButReadOnlyToolsOnlyInACloudRun checks that a
// cloud run whose repository list cannot be fetched refuses every tool but the read-only ones,
// since Skills cannot tell whether the checkout must be guarded, and runs no tracked dispatcher,
// while a laptop, which never fetches the list here, runs the checkout's own dispatcher as before.
func TestPreToolUse_aListThatCannotBeFetchedRefusesAllButReadOnlyToolsOnlyInACloudRun(t *testing.T) {
	modes := map[string]func(t *testing.T){"on a laptop": func(*testing.T) {}}
	for name, mode := range cloudModes {
		modes["in a cloud run "+name] = mode
	}
	for name, mode := range modes {
		t.Run(name, func(t *testing.T) {
			repo, _ := recordEnv(t, true)
			skillstest.NotCutOver(t, repo)
			trackRefusingDispatcher(t, repo)
			withoutList(t)
			mode(t)
			t.Setenv(machine.EnvToken, "kyt_ok")
			var lists atomic.Int32
			failing := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
				lists.Add(1)
				http.Error(w, "unavailable", http.StatusServiceUnavailable)
			}))
			t.Cleanup(failing.Close)
			t.Setenv(config.EnvAPIURL, failing.URL)
			call := func(tool string, input map[string]any) map[string]any {
				return map[string]any{"cwd": repo, "session_id": "fresh-1", "hook_event_name": "PreToolUse", "tool_name": tool, "tool_input": input}
			}
			refused := []map[string]any{call("Write", map[string]any{"file_path": filepath.Join(repo, "notes.md")})}
			for _, tool := range toolsBeyondReadOnly {
				refused = append(refused, call(tool, map[string]any{"command": "ls"}))
			}

			for _, c := range refused {
				stdout, stderr, err := runHook(t, "pre-tool-use", c)
				if name == "on a laptop" {
					assertDispatcherRefused(t, c["tool_name"], stdout, stderr, err)
					continue
				}
				// Skills refuses the tool, and the branch's dispatcher does not run.
				if err != nil || !strings.Contains(stdout, `"permissionDecision":"deny"`) || !strings.Contains(stdout, unknownListRefusal) || stderr != "" {
					t.Fatalf("%s: err = %v, stdout = %q, stderr = %q; want Skills' refusal alone", c["tool_name"], err, stdout, stderr)
				}
			}
			if kind := skillstest.CheckoutOf(t, repo).Kind; kind != delivery.NotSkills {
				t.Fatalf("kind = %v, want NotSkills", kind)
			}
			if name == "on a laptop" {
				if n := lists.Load(); n != 0 {
					t.Fatalf("a laptop fetched the list %d times, want never", n)
				}
				return
			}
			// A read-only tool, or a subagent's report, goes on; the failed fetch is reported.
			for _, c := range []map[string]any{
				call("Read", map[string]any{"file_path": filepath.Join(repo, "notes.md")}),
				call("Grep", map[string]any{"pattern": "x"}),
				call("SubagentHandback", map[string]any{"message": "report"}),
			} {
				stdout, stderr, err := runHook(t, "pre-tool-use", c)
				if err != nil || stdout != "" || !oneLine(stderr) || !strings.HasPrefix(stderr, "oba skills hook: ") || strings.Contains(stderr, "refused") {
					t.Fatalf("%s: err = %v, stdout = %q, stderr = %q; want only the failed fetch reported", c["tool_name"], err, stdout, stderr)
				}
			}
			if n := lists.Load(); n != 1 {
				t.Fatalf("the list was asked for %d times, want once", n)
			}
		})
	}
}

// TestPreToolUse_aDamagedListRefusesAGuardedToolOnlyInACloudRun checks one failure to recognise
// the checkout on both: a laptop reports it and runs the checkout's own dispatcher, a cloud run
// refuses the guarded tool with the cause.
func TestPreToolUse_aDamagedListRefusesAGuardedToolOnlyInACloudRun(t *testing.T) {
	modes := map[string]func(t *testing.T){"on a laptop": func(*testing.T) {}}
	for name, mode := range cloudModes {
		modes["in a cloud run "+name] = mode
	}
	for name, mode := range modes {
		t.Run(name, func(t *testing.T) {
			repo, _ := recordEnv(t, true)
			trackRefusingDispatcher(t, repo)
			path, err := delivery.RepositoryListPath()
			if err != nil {
				t.Fatal(err)
			}
			if err := os.WriteFile(path, []byte("{not json"), 0o600); err != nil {
				t.Fatal(err)
			}
			mode(t)

			stdout, stderr, err := runHook(t, "pre-tool-use", map[string]any{"cwd": repo, "session_id": "fresh-1",
				"hook_event_name": "PreToolUse", "tool_name": "Bash", "tool_input": map[string]any{"command": "ls"}})

			if name == "on a laptop" {
				var exit *exitcode.Error
				if !errors.As(err, &exit) || exit.Code != 2 || stdout != "" || !strings.Contains(stderr, path) || !strings.HasSuffix(stderr, "refused\n") {
					t.Fatalf("err = %v, stdout = %q, stderr = %q; want the failure reported and the dispatcher's exit 2", err, stdout, stderr)
				}
				return
			}
			if err != nil || !strings.Contains(stdout, `"permissionDecision":"deny"`) || !strings.Contains(stdout, unknownListRefusal) ||
				!strings.Contains(stdout, path) || stderr != "" {
				t.Fatalf("err = %v, stdout = %q, stderr = %q; want Skills' refusal naming the list", err, stdout, stderr)
			}
		})
	}
}

// TestPreToolUse_aCloudRunRefusesNothingInACheckoutTheFetchedListDoesNotName checks that a list
// fetched without the checkout's repository is an answer, not a failure: the checkout is not
// Skills', and its tools run.
func TestPreToolUse_aCloudRunRefusesNothingInACheckoutTheFetchedListDoesNotName(t *testing.T) {
	for name, mode := range cloudModes {
		t.Run(name, func(t *testing.T) {
			repo, _ := recordEnv(t, false)
			withoutList(t)
			mode(t)
			skills := newIngestSkills(t, 0)
			calls := []map[string]any{
				{"tool_name": "Bash", "tool_input": map[string]any{"command": "ls"}},
				{"tool_name": "Write", "tool_input": map[string]any{"file_path": filepath.Join(repo, "notes.md")}},
			}
			for _, call := range calls {
				call["cwd"], call["session_id"], call["hook_event_name"] = repo, "fresh-1", "PreToolUse"
				if stdout, stderr, err := runHook(t, "pre-tool-use", call); err != nil || stdout != "" || stderr != "" {
					t.Fatalf("%s: err = %v, stdout = %q, stderr = %q; want it run", call["tool_name"], err, stdout, stderr)
				}
			}
			if lists, _ := skills.counts(); lists != 1 {
				t.Fatalf("the list was fetched %d times, want once", lists)
			}
		})
	}
}

func TestNotCutOver_aFreshCloudVMFetchesTheListOnceAndNamesEveryTitle(t *testing.T) {
	for name, mode := range cloudModes {
		t.Run(name, func(t *testing.T) {
			repo, _ := recordEnv(t, true)
			skillstest.NotCutOver(t, repo)
			withoutList(t)
			mode(t)
			list := newIngestSkills(t, 0)
			lk := &skillstest.LessonsSkills{Delivery: list.Config.Handler}
			server := httptest.NewServer(lk)
			t.Cleanup(server.Close)
			t.Setenv(config.EnvAPIURL, server.URL)
			lk.Set(lesson("l1", "Use the factory", "2026-10-01T10:00:00Z"), lesson("l2", "Pin the base image", "2026-10-02T10:00:00Z"))

			context := startOwn(t, repo, "cloud-1")

			if want := guidance + "\n- Use the factory\n- Pin the base image" + textHint; context != want {
				t.Fatalf("context = %q, want %q", context, want)
			}
			if lists, _ := list.counts(); lists != 1 {
				t.Fatalf("the list was fetched %d times, want once", lists)
			}
			if kind := skillstest.CheckoutOf(t, repo).Kind; kind != delivery.NotCutOver {
				t.Fatalf("kind = %v", kind)
			}
			assertUntouched(t, repo)
		})
	}
}

func TestRecordHook_aCheckoutNotCutOverRecordsEveryEventAndACloudRunFlushes(t *testing.T) {
	modes := map[string]func(t *testing.T){"on a laptop": func(*testing.T) {}}
	for name, mode := range cloudModes {
		modes["in a cloud run "+name] = mode
	}
	for name, mode := range modes {
		t.Run(name, func(t *testing.T) {
			repo, state := recordEnv(t, true)
			skillstest.NotCutOver(t, repo)
			mode(t)
			calls := fakeFlush(t, nil)
			events := []string{"SessionStart", "UserPromptSubmit", "PreToolUse", "Stop", "SessionEnd"}
			for _, event := range events {
				if stdout, stderr, err := record(t, repo, event, "own-rec"); err != nil || stdout != "" || stderr != "" {
					t.Fatalf("%s: err = %v, stdout = %q, stderr = %q; want a silent success", event, err, stdout, stderr)
				}
			}
			if got := queuedEvents(t, state, "own-rec"); strings.Join(got, ",") != strings.Join(events, ",") {
				t.Fatalf("queued %v, want %v", got, events)
			}
			wantFlushes := 2
			if name == "on a laptop" {
				wantFlushes = 0
			}
			if len(*calls) != wantFlushes {
				t.Fatalf("flushed %d times, want %d", len(*calls), wantFlushes)
			}
			assertUntouched(t, repo)
		})
	}
}

func TestLessonTitlesContext_namesWhatFitsUnderTheHeaderAndCountsTheRest(t *testing.T) {
	changed := make([]string, 300)
	for i := range changed {
		changed[i] = fmt.Sprintf("Lesson %03d %s", i, strings.Repeat("t", 60))
	}

	text, told := lessonTitlesContext(changed, len(changed), maxContext)

	if !told || len(text) > maxContext || !strings.HasPrefix(text, guidance+"\n- Lesson 000 ") || !strings.HasSuffix(text, textHint) {
		t.Fatalf("told = %v, length = %d, text starts %q", told, len(text), text[:min(len(text), 200)])
	}
	named := strings.Count(text, "\n- ")
	if named == 0 || !strings.Contains(text, fmt.Sprintf("\nand %d more, see oba skills lessons list", len(changed)-named)) {
		t.Fatalf("named %d, text ends %q", named, text[len(text)-200:])
	}

	if text, told := lessonTitlesContext(nil, 5, maxContext); text != "" || !told {
		t.Fatalf("nothing changed: %q, told = %v", text, told)
	}
	if text, told := lessonTitlesContext(changed, len(changed), len(guidance)); text != "" || told {
		t.Fatalf("no room: %q, told = %v", text, told)
	}
}
