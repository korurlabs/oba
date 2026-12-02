package hook

import (
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"sync"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/machine"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

const (
	// pushAllowancePath is where Kaya answers whether an agent may push to a branch.
	pushAllowancePath = "/kaya/delivery/agent-runs/push-allowance"
	// pushToken is the token in the origin remote of the push tests; it must reach neither Kaya
	// nor the session.
	pushToken = "ghs_token_in_the_remote"
)

// pushKaya is a fake Kaya that answers every push allowance question with status and body and
// keeps the query of each.
type pushKaya struct {
	status  int
	body    string
	mu      sync.Mutex
	queries []url.Values
}

func (k *pushKaya) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet || r.URL.Path != pushAllowancePath {
		http.NotFound(w, r)
		return
	}
	k.mu.Lock()
	k.queries = append(k.queries, r.URL.Query())
	k.mu.Unlock()
	w.WriteHeader(k.status)
	_, _ = io.WriteString(w, k.body)
}

// asked is every query Kaya received, oldest first.
func (k *pushKaya) asked() []url.Values {
	k.mu.Lock()
	defer k.mu.Unlock()
	return append([]url.Values(nil), k.queries...)
}

// allowanceBody is Kaya's answer to a push allowance question.
func allowanceBody(allowed bool, pushesUsed, maxPushes int) string {
	data, _ := json.Marshal(map[string]any{"success": true, "message": "Push allowance retrieved",
		"data": map[string]any{"allowed": allowed, "pushesUsed": pushesUsed, "maxPushes": maxPushes}})
	return string(data)
}

// setupPush is a checkout on branch main that Kaya does not deliver, whose origin remote carries a
// token as its password, and a fake Kaya that answers the push allowance with status and body.
// The caller makes the run a cloud run or leaves it a laptop.
func setupPush(t *testing.T, status int, body string) (repo string, kaya *pushKaya) {
	t.Helper()
	repo, _ = recordEnv(t, false)
	gitIn(t, repo, "remote", "set-url", "origin", "https://x-access-token:"+pushToken+"@github.com/Someone/Private.git")
	kaya = &pushKaya{status: status, body: body}
	server := httptest.NewServer(kaya)
	t.Cleanup(server.Close)
	t.Setenv(config.EnvAPIURL, server.URL)
	return repo, kaya
}

// bashCall is the PreToolUse event of a Bash call of command in dir.
func bashCall(dir, command string) map[string]any {
	return map[string]any{"cwd": dir, "session_id": "push-1", "hook_event_name": "PreToolUse",
		"tool_name": "Bash", "tool_input": map[string]any{"command": command}}
}

// refusalOf is the reason of the refusal the hook printed, empty when it printed none.
func refusalOf(t *testing.T, stdout string) string {
	t.Helper()
	if stdout == "" {
		return ""
	}
	var answer struct {
		HookSpecificOutput struct {
			Decision string `json:"permissionDecision"`
			Reason   string `json:"permissionDecisionReason"`
		} `json:"hookSpecificOutput"`
	}
	if err := json.Unmarshal([]byte(stdout), &answer); err != nil {
		t.Fatalf("the hook printed %q: %v", stdout, err)
	}
	if answer.HookSpecificOutput.Decision != "deny" {
		t.Fatalf("the hook printed %q, want a refusal or nothing", stdout)
	}
	return answer.HookSpecificOutput.Reason
}

// TestIsGitPush_findsAPushWhereverTheCommandRunsIt checks which Bash commands count as a git push:
// a push after a separator, a quote or a path, and behind git's own options, but not another git
// command, a word that only starts with push, or git inside another word.
func TestIsGitPush_findsAPushWhereverTheCommandRunsIt(t *testing.T) {
	for command, want := range map[string]bool{
		"git push":                                true,
		"git push origin HEAD":                    true,
		"git push -u origin agent/ops-12":         true,
		"cd repo && git push":                     true,
		"git commit -m x; git push":               true,
		"make test\ngit push":                     true,
		"git -C /work/repo push":                  true,
		"git -c credential.helper= push origin x": true,
		"git --no-pager push":                     true,
		"/usr/bin/git push":                       true,
		`bash -c "git push"`:                      true,
		"(git push)":                              true,
		"git status":                              false,
		"git pushd":                               false,
		"git log --grep push":                     false,
		"legit push":                              false,
		"gh pr create --fill":                     false,
		"echo pushing; git fetch origin":          false,
		"":                                        false,
	} {
		if got := isGitPush(command); got != want {
			t.Errorf("isGitPush(%q) = %v, want %v", command, got, want)
		}
	}
}

// TestPreToolUse_aCloudPushAsksKayaWithTheRepositoryAndBranchAndGoesOnWhenAllowed checks the
// allowed case in both kinds of cloud run: the hook asks Kaya once with the origin's owner/name in
// lower case, without the remote's token, and the branch checked out, and then refuses nothing.
func TestPreToolUse_aCloudPushAsksKayaWithTheRepositoryAndBranchAndGoesOnWhenAllowed(t *testing.T) {
	for name, mode := range cloudModes {
		t.Run(name, func(t *testing.T) {
			repo, kaya := setupPush(t, http.StatusOK, allowanceBody(true, 3, 10))
			mode(t)

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push origin HEAD"))

			if err != nil || stdout != "" || stderr != "" {
				t.Fatalf("err = %v, stdout = %q, stderr = %q; want the push let through", err, stdout, stderr)
			}
			asked := kaya.asked()
			if len(asked) != 1 || asked[0].Get("repository") != "someone/private" || asked[0].Get("branch") != "main" {
				t.Fatalf("Kaya was asked %v, want once for someone/private and main", asked)
			}
			if strings.Contains(asked[0].Encode(), pushToken) {
				t.Fatalf("the remote's token reached Kaya: %v", asked[0])
			}
		})
	}
}

// TestPreToolUse_aCloudPushIsRefusedWithTheCauseWhenKayaRefusesIt checks both refusals Kaya can
// give: the pull request on the branch used all its pushes, or the pull request belongs to another
// agent. Each is refused with a reason that names its cause.
func TestPreToolUse_aCloudPushIsRefusedWithTheCauseWhenKayaRefusesIt(t *testing.T) {
	for name, tc := range map[string]struct {
		body string
		want string
	}{
		"every push is used":     {allowanceBody(false, 10, 10), "the open agent pull request on this branch used 10 of its 10 pushes"},
		"another agent's branch": {allowanceBody(false, 2, 10), "the open pull request on this branch belongs to another agent"},
	} {
		t.Run(name, func(t *testing.T) {
			repo, kaya := setupPush(t, http.StatusOK, tc.body)
			t.Setenv(machine.EnvRemote, "true")

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push"))

			reason := refusalOf(t, stdout)
			if err != nil || stderr != "" || !strings.HasPrefix(reason, "Kaya refuses this push to main of someone/private: ") ||
				!strings.Contains(reason, tc.want) {
				t.Fatalf("err = %v, stderr = %q, reason = %q; want a refusal naming %q", err, stderr, reason, tc.want)
			}
			if n := len(kaya.asked()); n != 1 {
				t.Fatalf("Kaya was asked %d times, want once", n)
			}
		})
	}
}

// TestPreToolUse_aCloudPushIsRefusedWhenKayaCannotBeAsked checks that the hook fails closed: Kaya
// out of reach, or answering with an error instead of an allowance, refuses the push with a reason
// that says Kaya could not be asked.
func TestPreToolUse_aCloudPushIsRefusedWhenKayaCannotBeAsked(t *testing.T) {
	for name, prepare := range map[string]func(t *testing.T, kaya *pushKaya){
		"Kaya is out of reach": func(t *testing.T, _ *pushKaya) {
			closed := httptest.NewServer(http.NotFoundHandler())
			closed.Close()
			t.Setenv(config.EnvAPIURL, closed.URL)
		},
		"Kaya answers with an error": func(_ *testing.T, kaya *pushKaya) {
			kaya.status = http.StatusInternalServerError
			kaya.body = `{"success":false,"error":{"code":"GEN_SYS_001","message":"Unexpected error."}}`
		},
	} {
		t.Run(name, func(t *testing.T) {
			repo, kaya := setupPush(t, http.StatusOK, allowanceBody(true, 0, 10))
			t.Setenv(machine.EnvRemote, "true")
			prepare(t, kaya)

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push"))

			reason := refusalOf(t, stdout)
			if err != nil || stderr != "" ||
				!strings.HasPrefix(reason, "Kaya could not be asked whether this push to main of someone/private is allowed, so it is refused: ") {
				t.Fatalf("err = %v, stderr = %q, reason = %q; want the push refused", err, stderr, reason)
			}
		})
	}
}

// TestPreToolUse_aCloudPushIsRefusedWithoutAskingWhenGitCannotNameItsTarget checks that a push
// whose repository or branch git cannot name is refused before Kaya is asked: a checkout without
// an origin remote, one whose origin names no repository, and a detached HEAD. The reason never
// holds the remote's URL, which may carry a token.
func TestPreToolUse_aCloudPushIsRefusedWithoutAskingWhenGitCannotNameItsTarget(t *testing.T) {
	for name, tc := range map[string]struct {
		prepare func(t *testing.T, repo string)
		want    string
	}{
		"no origin remote": {func(t *testing.T, repo string) {
			gitIn(t, repo, "remote", "remove", "origin")
		}, "read the origin remote of "},
		"an origin that names no repository": {func(t *testing.T, repo string) {
			gitIn(t, repo, "remote", "set-url", "origin", "https://x-access-token:"+pushToken+"@github.com/only-an-owner")
		}, "names no repository"},
		"a detached HEAD": {func(t *testing.T, repo string) {
			gitIn(t, repo, "checkout", "-q", "--detach")
		}, "no branch is checked out in "},
	} {
		t.Run(name, func(t *testing.T) {
			repo, kaya := setupPush(t, http.StatusOK, allowanceBody(true, 0, 10))
			t.Setenv(machine.EnvRemote, "true")
			tc.prepare(t, repo)

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push"))

			reason := refusalOf(t, stdout)
			if err != nil || stderr != "" || !strings.HasPrefix(reason, "This push could not be checked with Kaya, so it is refused: ") ||
				!strings.Contains(reason, tc.want) {
				t.Fatalf("err = %v, stderr = %q, reason = %q; want a refusal naming %q", err, stderr, reason, tc.want)
			}
			if strings.Contains(reason, pushToken) {
				t.Fatalf("the reason holds the remote's token: %q", reason)
			}
			if asked := kaya.asked(); len(asked) != 0 {
				t.Fatalf("Kaya was asked %v, want never", asked)
			}
		})
	}
}

// TestPreToolUse_asksKayaOnlyAboutAPushInACloudRun checks that the hook leaves Kaya alone for
// every call that is not a git push in a cloud run: another Bash command or another tool in a cloud
// run, and a push on a laptop, where a person pushes.
func TestPreToolUse_asksKayaOnlyAboutAPushInACloudRun(t *testing.T) {
	for name, tc := range map[string]struct {
		cloud bool
		call  func(repo string) map[string]any
	}{
		"another command in a cloud run": {true, func(repo string) map[string]any { return bashCall(repo, "git status") }},
		"another tool in a cloud run": {true, func(repo string) map[string]any {
			return map[string]any{"cwd": repo, "session_id": "push-1", "hook_event_name": "PreToolUse",
				"tool_name": "Write", "tool_input": map[string]any{"file_path": "notes.md", "content": "git push"}}
		}},
		"a push on a laptop": {false, func(repo string) map[string]any { return bashCall(repo, "git push") }},
	} {
		t.Run(name, func(t *testing.T) {
			repo, kaya := setupPush(t, http.StatusOK, allowanceBody(false, 10, 10))
			if tc.cloud {
				t.Setenv(machine.EnvRemote, "true")
			}

			stdout, _, err := runHook(t, "pre-tool-use", tc.call(repo))

			if err != nil || refusalOf(t, stdout) != "" {
				t.Fatalf("err = %v, stdout = %q; want nothing refused", err, stdout)
			}
			if asked := kaya.asked(); len(asked) != 0 {
				t.Fatalf("Kaya was asked %v, want never", asked)
			}
		})
	}
}

// TestOriginRepository_isTheLastTwoSegmentsOfThePushURL checks the repository read from the origin
// remote: owner/name in lower case from an https, an ssh and an scp-like remote, without the user
// and password, from the push URL when one is set, and behind the prefix of a local git proxy.
func TestOriginRepository_isTheLastTwoSegmentsOfThePushURL(t *testing.T) {
	repo, _ := recordEnv(t, false)
	for remote, want := range map[string]string{
		"https://x-access-token:" + pushToken + "@github.com/Someone/Private.git": "someone/private",
		"ssh://git@github.com:22/someone/private.git":                             "someone/private",
		"git@github.com:someone/private.git":                                      "someone/private",
		"http://proxy@127.0.0.1:43123/git/someone/private":                        "someone/private",
	} {
		gitIn(t, repo, "remote", "set-url", "origin", remote)
		if got, err := originRepository(t.Context(), repo); err != nil || got != want {
			t.Errorf("origin %q: got %q, %v; want %q", remote, got, err, want)
		}
	}
	gitIn(t, repo, "remote", "set-url", "origin", "git@github.com:someone/fetch-only.git")
	gitIn(t, repo, "remote", "set-url", "--push", "origin", "git@github.com:someone/pushed.git")
	if got, err := originRepository(t.Context(), repo); err != nil || got != "someone/pushed" {
		t.Errorf("with a push URL: got %q, %v; want someone/pushed", got, err)
	}
}
