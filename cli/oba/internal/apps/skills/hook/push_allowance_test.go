package hook

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/skillstest"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
)

const (
	// pushAllowancePath is where Skills answers whether an agent may push to a branch.
	pushAllowancePath = "/skills/delivery/agent-runs/push-allowance"
	// pushToken is the token in the origin remote of the push tests; it must reach neither Skills
	// nor the session.
	pushToken = "ghs_token_in_the_remote"
)

// pushSkills is a fake Skills that answers every push allowance question with status and body and
// keeps the query of each.
type pushSkills struct {
	status  int
	body    string
	mu      sync.Mutex
	queries []url.Values
}

func (k *pushSkills) ServeHTTP(w http.ResponseWriter, r *http.Request) {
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

// asked is every query Skills received, oldest first.
func (k *pushSkills) asked() []url.Values {
	k.mu.Lock()
	defer k.mu.Unlock()
	return append([]url.Values(nil), k.queries...)
}

// allowanceBody is Skills' answer to a push allowance question, with reason as its code; an empty
// reason leaves the field out.
func allowanceBody(allowed bool, reason string, pushesUsed, maxPushes int) string {
	answer := map[string]any{"allowed": allowed, "pushesUsed": pushesUsed, "maxPushes": maxPushes}
	if reason != "" {
		answer["reason"] = reason
	}
	data, _ := json.Marshal(map[string]any{"success": true, "message": "Push allowance retrieved", "data": answer})
	return string(data)
}

// setupPush is a checkout on branch main that Skills does not deliver, whose origin remote carries a
// token as its password and names main as its default branch at the same commit, and a fake Skills
// that answers the push allowance with status and body. The caller makes the run a cloud run or
// leaves it a laptop.
func setupPush(t *testing.T, status int, body string) (repo string, skills *pushSkills) {
	t.Helper()
	repo, _ = recordEnv(t, false)
	gitIn(t, repo, "remote", "set-url", "origin", "https://x-access-token:"+pushToken+"@github.com/Someone/Private.git")
	// What a clone records: origin's main and origin/HEAD pointing at it, the default branch the
	// agent configuration check compares against.
	gitIn(t, repo, "update-ref", "refs/remotes/origin/main", "HEAD")
	gitIn(t, repo, "symbolic-ref", "refs/remotes/origin/HEAD", "refs/remotes/origin/main")
	skills = &pushSkills{status: status, body: body}
	server := httptest.NewServer(skills)
	t.Cleanup(server.Close)
	t.Setenv(config.EnvAPIURL, server.URL)
	return repo, skills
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

// TestPreToolUse_aCloudPushAsksSkillsWithTheRepositoryAndBranchAndGoesOnWhenAllowed checks the
// allowed case for each reason Skills allows a push with (a person's machine, the agent's own
// running run, its own open pull request) in both kinds of cloud run: the hook asks Skills once with
// the origin's owner/name in lower case, without the remote's token, and the branch checked out,
// and then refuses nothing.
func TestPreToolUse_aCloudPushAsksSkillsWithTheRepositoryAndBranchAndGoesOnWhenAllowed(t *testing.T) {
	for _, reason := range []string{client.PushReasonNotAnAgent, client.PushReasonOwnRun, client.PushReasonOwnPullRequest} {
		for name, mode := range cloudModes {
			t.Run(reason+" "+name, func(t *testing.T) {
				repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, reason, 3, 10))
				mode(t)

				stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push origin HEAD"))

				if err != nil || stdout != "" || stderr != "" {
					t.Fatalf("err = %v, stdout = %q, stderr = %q; want the push let through", err, stdout, stderr)
				}
				asked := skills.asked()
				if len(asked) != 1 || asked[0].Get("repository") != "someone/private" || asked[0].Get("branch") != "main" {
					t.Fatalf("Skills was asked %v, want once for someone/private and main", asked)
				}
				if strings.Contains(asked[0].Encode(), pushToken) {
					t.Fatalf("the remote's token reached Skills: %v", asked[0])
				}
			})
		}
	}
}

// TestPreToolUse_aCloudPushSendsTheSessionIDOnlyWhenTheSessionHasOne checks that the hook sends the
// id of the session on the web, by which Skills tells the session of the run that owns the branch from
// another session of the same agent, and sends no sessionId at all when the variable is not set.
func TestPreToolUse_aCloudPushSendsTheSessionIDOnlyWhenTheSessionHasOne(t *testing.T) {
	for name, sessionID := range map[string]string{"session on the web": "session_01AbCdEf", "no session id": ""} {
		t.Run(name, func(t *testing.T) {
			repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
			t.Setenv(machine.EnvRemote, "true")
			want := url.Values{"repository": {"someone/private"}, "branch": {"main"}}
			if sessionID != "" {
				t.Setenv(machine.EnvRemoteSessionID, sessionID)
				want.Set("sessionId", sessionID)
			}

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push"))

			asked := skills.asked()
			if err != nil || stdout != "" || stderr != "" || len(asked) != 1 || asked[0].Encode() != want.Encode() {
				t.Fatalf("err = %v, stdout = %q, stderr = %q, Skills was asked %v; want the push let through after one "+
					"question %v", err, stdout, stderr, asked, want)
			}
		})
	}
}

// TestPreToolUse_aCloudPushIsRefusedWithTheCauseWhenSkillsRefusesIt checks each reason Skills refuses
// a push with: the pull request on the branch used all its pushes, changes agent configuration or
// belongs to another agent, the branch is not the agent's own, or another session of the agent owns
// it. Each is refused with Skills' code and the sentence that names its cause.
func TestPreToolUse_aCloudPushIsRefusedWithTheCauseWhenSkillsRefusesIt(t *testing.T) {
	for name, tc := range map[string]struct {
		body string
		want string
	}{
		"every push is used": {allowanceBody(false, client.PushReasonPushesUsed, 10, 10),
			"PUSHES_USED: the open agent pull request on this branch used 10 of its 10 pushes, so a person takes it over from here"},
		"agent configuration": {allowanceBody(false, client.PushReasonAgentConfiguration, 2, 10),
			"AGENT_CONFIGURATION: the open agent pull request on this branch changes agent configuration, which only a person may change"},
		"another agent's branch": {allowanceBody(false, client.PushReasonOtherAgent, 0, 0),
			"OTHER_AGENT: the branch is the head of another agent's open pull request, or of one whose run Skills cannot find"},
		"not the agent's own branch": {allowanceBody(false, client.PushReasonNotOwnBranch, 0, 0),
			"NOT_OWN_BRANCH: the branch is neither the branch of a running run of this agent nor the head of its open pull request"},
		"another session of the agent": {allowanceBody(false, client.PushReasonNotTheRunSession, 0, 0),
			"NOT_THE_RUN_SESSION: the branch belongs to a run of this agent that another session works"},
	} {
		t.Run(name, func(t *testing.T) {
			repo, skills := setupPush(t, http.StatusOK, tc.body)
			t.Setenv(machine.EnvRemote, "true")

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push"))

			reason := refusalOf(t, stdout)
			if err != nil || stderr != "" || reason != "Skills refuses this push to main of someone/private with the code "+tc.want {
				t.Fatalf("err = %v, stderr = %q, reason = %q; want the refusal naming %q", err, stderr, reason, tc.want)
			}
			if n := len(skills.asked()); n != 1 {
				t.Fatalf("Skills was asked %d times, want once", n)
			}
		})
	}
}

// TestPreToolUse_aCloudPushThroughMonitorOrPowerShellAsksSkills checks that a git push in the
// command of another shell tool meets the same check as one through Bash: Skills is asked once and
// its refusal stands.
func TestPreToolUse_aCloudPushThroughMonitorOrPowerShellAsksSkills(t *testing.T) {
	for _, tool := range []string{"Monitor", "PowerShell"} {
		t.Run(tool, func(t *testing.T) {
			repo, skills := setupPush(t, http.StatusOK, allowanceBody(false, client.PushReasonPushesUsed, 10, 10))
			t.Setenv(machine.EnvRemote, "true")
			call := bashCall(repo, "git push origin HEAD")
			call["tool_name"] = tool

			stdout, stderr, err := runHook(t, "pre-tool-use", call)

			want := "Skills refuses this push to main of someone/private with the code PUSHES_USED: "
			if reason := refusalOf(t, stdout); err != nil || stderr != "" || !strings.HasPrefix(reason, want) {
				t.Fatalf("err = %v, stderr = %q, reason = %q; want Skills' refusal", err, stderr, reason)
			}
			if n := len(skills.asked()); n != 1 {
				t.Fatalf("Skills was asked %d times, want once", n)
			}
		})
	}
}

// TestPreToolUse_aCloudPushIsRefusedWithWaitAndPushLaterWhileSkillsHasNotCheckedTheHead checks the
// refusal Skills gives while it has not read the newest head of the agent's pull request on GitHub:
// the hook refuses the push with the code HEAD_NOT_CHECKED and a sentence that tells the session
// to wait for Skills' next sweep and push again, and not to look for another way to push.
func TestPreToolUse_aCloudPushIsRefusedWithWaitAndPushLaterWhileSkillsHasNotCheckedTheHead(t *testing.T) {
	// Skills answers the push allowance with a refusal for an unchecked head; the counts are the
	// pull request's, which this refusal does not name.
	repo, skills := setupPush(t, http.StatusOK, allowanceBody(false, client.PushReasonHeadNotChecked, 3, 10))
	// The hook checks pushes only in a cloud run.
	t.Setenv(machine.EnvRemote, "true")

	stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push origin HEAD"))

	// The refusal carries the code, so a session can act on it, and the sentence says what to do:
	// wait for the sweep and push the same way again, since another way to push is not checked.
	want := "Skills refuses this push to main of someone/private with the code HEAD_NOT_CHECKED: " +
		"Skills has not yet checked the newest head of the open agent pull request on this branch " +
		"and checks it on its next sweep, every five minutes, so wait and push again later, and do not try another way to push"
	if reason := refusalOf(t, stdout); err != nil || stderr != "" || reason != want {
		t.Fatalf("err = %v, stderr = %q, reason = %q; want %q", err, stderr, reason, want)
	}
	// The hook asked Skills exactly once: the refusal is Skills' answer, not a check of the hook's own.
	if n := len(skills.asked()); n != 1 {
		t.Fatalf("Skills was asked %d times, want once", n)
	}
}

// TestPreToolUse_aCloudPushIsRefusedOnAnAnswerItCannotActOn checks that the hook fails closed on an
// answer it cannot read: a reason code this oba does not know, no reason at all, and an answer whose
// allowed flag contradicts its reason, either way. Each is refused with the flag and the code.
func TestPreToolUse_aCloudPushIsRefusedOnAnAnswerItCannotActOn(t *testing.T) {
	for name, tc := range map[string]struct {
		allowed bool
		reason  string
	}{
		"an unknown code that allows":       {true, "OWN_BRANCH_PREFIX"},
		"an unknown code that refuses":      {false, "RATE_LIMITED"},
		"no code that allows":               {true, ""},
		"no code that refuses":              {false, ""},
		"an allowance with a refusing code": {true, client.PushReasonPushesUsed},
		"a refusal with an allowing code":   {false, client.PushReasonOwnRun},
	} {
		t.Run(name, func(t *testing.T) {
			repo, skills := setupPush(t, http.StatusOK, allowanceBody(tc.allowed, tc.reason, 1, 10))
			t.Setenv(machine.EnvRemote, "true")

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push"))

			want := fmt.Sprintf("Skills answered this push to main of someone/private with allowed %t and the reason %q, "+
				"which this oba cannot act on, so it is refused", tc.allowed, tc.reason)
			if reason := refusalOf(t, stdout); err != nil || stderr != "" || reason != want {
				t.Fatalf("err = %v, stderr = %q, reason = %q; want %q", err, stderr, reason, want)
			}
			if n := len(skills.asked()); n != 1 {
				t.Fatalf("Skills was asked %d times, want once", n)
			}
		})
	}
}

// TestPreToolUse_aCloudPushIsRefusedWhenSkillsCannotBeAsked checks that the hook fails closed: Skills
// out of reach, or answering with an error instead of an allowance, refuses the push with a reason
// that says Skills could not be asked.
func TestPreToolUse_aCloudPushIsRefusedWhenSkillsCannotBeAsked(t *testing.T) {
	for name, prepare := range map[string]func(t *testing.T, skills *pushSkills){
		"Skills is out of reach": func(t *testing.T, _ *pushSkills) {
			closed := httptest.NewServer(http.NotFoundHandler())
			closed.Close()
			t.Setenv(config.EnvAPIURL, closed.URL)
		},
		"Skills answers with an error": func(_ *testing.T, skills *pushSkills) {
			skills.status = http.StatusInternalServerError
			skills.body = `{"success":false,"error":{"code":"GEN_SYS_001","message":"Unexpected error."}}`
		},
	} {
		t.Run(name, func(t *testing.T) {
			repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
			t.Setenv(machine.EnvRemote, "true")
			prepare(t, skills)

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push"))

			reason := refusalOf(t, stdout)
			if err != nil || stderr != "" ||
				!strings.HasPrefix(reason, "Skills could not be asked whether this push to main of someone/private is allowed, so it is refused: ") {
				t.Fatalf("err = %v, stderr = %q, reason = %q; want the push refused", err, stderr, reason)
			}
		})
	}
}

// TestPreToolUse_aCloudPushIsRefusedWithoutAskingWhenGitCannotNameItsTarget checks that a push
// whose repository or branch git cannot name is refused before Skills is asked: a checkout without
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
			repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
			t.Setenv(machine.EnvRemote, "true")
			tc.prepare(t, repo)

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push"))

			reason := refusalOf(t, stdout)
			if err != nil || stderr != "" || !strings.HasPrefix(reason, "This push could not be checked with Skills, so it is refused: ") ||
				!strings.Contains(reason, tc.want) {
				t.Fatalf("err = %v, stderr = %q, reason = %q; want a refusal naming %q", err, stderr, reason, tc.want)
			}
			if strings.Contains(reason, pushToken) {
				t.Fatalf("the reason holds the remote's token: %q", reason)
			}
			if asked := skills.asked(); len(asked) != 0 {
				t.Fatalf("Skills was asked %v, want never", asked)
			}
		})
	}
}

// TestPreToolUse_asksSkillsOnlyAboutAPushInACloudRun checks that the hook leaves Skills alone for
// every call that is not a git push in a cloud run: another Bash command or another tool in a cloud
// run, and a push on a laptop, where a person pushes.
func TestPreToolUse_asksSkillsOnlyAboutAPushInACloudRun(t *testing.T) {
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
			repo, skills := setupPush(t, http.StatusOK, allowanceBody(false, client.PushReasonPushesUsed, 10, 10))
			if tc.cloud {
				t.Setenv(machine.EnvRemote, "true")
			}

			stdout, _, err := runHook(t, "pre-tool-use", tc.call(repo))

			if err != nil || refusalOf(t, stdout) != "" {
				t.Fatalf("err = %v, stdout = %q; want nothing refused", err, stdout)
			}
			if asked := skills.asked(); len(asked) != 0 {
				t.Fatalf("Skills was asked %v, want never", asked)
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

// TestPushFormRefusal_allowsOnlyAPushOfTheBranchCheckedOutToOrigin checks every form of a push that
// is the whole call against the branch main: the plain forms that can only send main to origin
// pass, with -u, a quoted plain argument, a git binary's folder and an output redirection without
// an &; every form that could send something else, or whose arguments only the shell knows, is
// refused with its cause. A push among other commands never gets here: pushAlone refuses it first.
func TestPushFormRefusal_allowsOnlyAPushOfTheBranchCheckedOutToOrigin(t *testing.T) {
	for command, want := range map[string]string{
		"git push":                                       "",
		"git push origin":                                "",
		"git push -u origin main":                        "",
		"git push --set-upstream origin main":            "",
		"git push origin HEAD":                           "",
		"git push origin HEAD:main":                      "",
		"git push origin HEAD:refs/heads/main":           "",
		"git push origin main:main":                      "",
		`git push -u origin "main"`:                      "",
		"git push origin 'HEAD:main'":                    "",
		"/usr/bin/git push origin HEAD":                  "",
		"git push origin HEAD > /tmp/push.log":           "",
		"git push origin HEAD 2>/dev/null":               "",
		"git push origin main other":                     "it names more than one refspec",
		"git push origin HEAD:main HEAD:other":           "it names more than one refspec",
		"git push --all origin":                          "it sets the option --all of git push",
		"git push --mirror":                              "it sets the option --mirror of git push",
		"git push --tags origin":                         "it sets the option --tags of git push",
		"git push --repo=https://github.com/a/b.git":     "it sets the option --repo of git push",
		"git push origin HEAD:main --force":              "it sets the option --force of git push",
		"git push --no-verify origin HEAD":               "it sets the option --no-verify of git push",
		"git push --receive-pack=x origin HEAD":          "it sets the option --receive-pack of git push",
		"git push upstream HEAD":                         "it pushes to a remote other than origin, or to a URL",
		"git push https://github.com/someone/other HEAD": "it pushes to a remote other than origin, or to a URL",
		"git push origin HEAD:other":                     "its refspec sends the commits to a branch other than main",
		"git push origin main:refs/heads/other":          "its refspec sends the commits to a branch other than main",
		"git push origin other":                          "its refspec sends something other than the branch checked out, main",
		"git push origin :main":                          "its refspec sends something other than the branch checked out, main",
		"git push origin +HEAD:main":                     "its refspec forces the push",
		`git push -u origin "$(jq -r .branch b.json)"`:   "an argument of the push holds shell syntax, so the hook cannot tell what it names",
		"git push origin $BRANCH":                        "an argument of the push holds shell syntax, so the hook cannot tell what it names",
		`git push origin "HEAD:main`:                     "an argument of the push holds shell syntax, so the hook cannot tell what it names",
		"git -C /work/other push":                        "it sets options of git before push, which can change the checkout or what it pushes",
		"git -c remote.origin.push=HEAD:x push":          "it sets options of git before push, which can change the checkout or what it pushes",
	} {
		if got := pushFormRefusal(command, "main"); got != want {
			t.Errorf("pushFormRefusal(%q) = %q, want %q", command, got, want)
		}
	}
}

// TestPreToolUse_aCloudPushOfAnotherFormIsRefusedWithoutAskingSkills checks the refusal of a push
// form end to end: the reason says Skills was not asked, names the cause and the forms to use
// instead, and Skills is never asked.
func TestPreToolUse_aCloudPushOfAnotherFormIsRefusedWithoutAskingSkills(t *testing.T) {
	repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
	t.Setenv(machine.EnvRemote, "true")

	stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push origin HEAD:release"))

	want := "This push is refused before Skills is asked: its refspec sends the commits to a branch other than main. " +
		"Push the branch checked out with git push, git push origin, git push -u origin main, git push origin HEAD " +
		"or git push origin HEAD:main, with nothing else in its arguments"
	if reason := refusalOf(t, stdout); err != nil || stderr != "" || reason != want {
		t.Fatalf("err = %v, stderr = %q, reason = %q; want %q", err, stderr, reason, want)
	}
	if asked := skills.asked(); len(asked) != 0 {
		t.Fatalf("Skills was asked %v, want never", asked)
	}
}

// TestPushAlone_isTrueOnlyForAGitPushThatIsTheWholeCall checks which calls count as one git push and
// nothing else: the push of the loop workflow, git push origin HEAD alone, passes, also behind a git
// binary's folder and with an output redirection without an &. A separator anywhere in the call
// fails it, before or after the push, and so does any command in front of git, among them the
// known bypasses that change the branch, the config, the remote or the folder in the same call
// before the push runs, and the calls that only mention git push.
func TestPushAlone_isTrueOnlyForAGitPushThatIsTheWholeCall(t *testing.T) {
	for command, want := range map[string]bool{
		"git push origin HEAD":                 true,
		"  git push origin HEAD  ":             true,
		"git push":                             true,
		"git push -u origin main":              true,
		"/usr/bin/git push origin HEAD":        true,
		"git push origin HEAD > /tmp/push.log": true,
		"git push origin HEAD 2>/dev/null":     true,
		"git -C /work/other push":              true, // one push; pushFormRefusal refuses its options
		// A separator anywhere in the call, also after the push and also inside it.
		"git push origin HEAD; echo done":               false,
		"git push origin HEAD && echo done":             false,
		"git push origin HEAD 2>&1":                     false,
		"git push origin HEAD > /tmp/push.log 2>&1":     false,
		"git push origin HEAD 2>&1 | tail -5":           false,
		"git push origin HEAD &":                        false,
		"git push origin HEAD\necho done":               false,
		"(git push)":                                    false,
		"echo `git push`":                               false,
		"echo $(git push origin HEAD)":                  false,
		"git push origin HEAD; git push origin HEAD:x":  false,
		"git push;git push upstream":                    false,
		"git commit -q -m x && git push -u origin main": false,
		"cd /work/other && git push origin HEAD":        false,
		"pushd ../other; git push":                      false,
		// The bypasses: each changes what the push sends after the hook read git.
		"git checkout -B claude/other origin/claude/other && git cherry-pick abc && git push origin HEAD":              false,
		"git config remote.origin.push HEAD:refs/heads/other && git push":                                              false,
		"export GIT_CONFIG_COUNT=1 GIT_CONFIG_KEY_0=remote.origin.push GIT_CONFIG_VALUE_0=HEAD:refs/heads/x; git push": false,
		"export GIT_DIR=/tmp/x/.git; git push origin HEAD":                                                             false,
		"git remote set-url --push origin https://github.com/o/other.git && git push origin HEAD":                      false,
		// A command in front of git runs the push in a way the hook cannot read, or only names it.
		`bash -c "git push origin HEAD"`:             false,
		"env GIT_CONFIG_COUNT=1 git push":            false,
		"GIT_DIR=/tmp/x/.git git push origin HEAD":   false,
		`grep -rn "git push" internal/`:              false,
		`git commit -m "document git push refusals"`: false,
		"git log --oneline --grep 'git push'":        false,
		"echo git push":                              false,
		`git push origin "git push"`:                 false,
	} {
		if got := pushAlone(command); got != want {
			t.Errorf("pushAlone(%q) = %v, want %v", command, got, want)
		}
	}
}

// TestPreToolUse_aCloudCallThatMentionsGitPushIsRefusedWithWhatToDo checks, end to end, the
// refusal of a call that holds git push without being a push of its own: the known bypasses that
// change what the push sends in the same call, a push with a separator after it, and the four
// calls that only mention git push are each refused with the one reason that says to push in a call of its own and to
// write other calls without the words, and Skills is never asked. The push of the loop workflow, git
// push origin HEAD alone, still asks Skills once and goes on.
func TestPreToolUse_aCloudCallThatMentionsGitPushIsRefusedWithWhatToDo(t *testing.T) {
	want := "This call mentions git push but is not a push of its own, so it is refused. " +
		"A push goes in a Bash call of its own, as git push origin HEAD with nothing before or after it. " +
		"Write every other call without the words git push."
	for _, command := range []string{
		"git checkout -B claude/other origin/claude/other && git cherry-pick abc && git push origin HEAD",
		"git config remote.origin.push HEAD:refs/heads/other && git push",
		"export GIT_CONFIG_COUNT=1 GIT_CONFIG_KEY_0=remote.origin.push GIT_CONFIG_VALUE_0=HEAD:refs/heads/x; git push",
		"export GIT_DIR=/tmp/x/.git; git push origin HEAD",
		"git remote set-url --push origin https://github.com/o/other.git && git push origin HEAD",
		"git push origin HEAD 2>&1",
		`grep -rn "git push" internal/`,
		`git commit -m "document git push refusals"`,
		"git log --oneline --grep 'git push'",
		"echo git push",
	} {
		t.Run(command, func(t *testing.T) {
			repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
			t.Setenv(machine.EnvRemote, "true")

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, command))

			if reason := refusalOf(t, stdout); err != nil || stderr != "" || reason != want {
				t.Fatalf("err = %v, stderr = %q, reason = %q; want %q", err, stderr, reason, want)
			}
			if asked := skills.asked(); len(asked) != 0 {
				t.Fatalf("Skills was asked %v, want never", asked)
			}
		})
	}
	t.Run("the push of the loop workflow", func(t *testing.T) {
		repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
		t.Setenv(machine.EnvRemote, "true")

		stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push origin HEAD"))

		if err != nil || stdout != "" || stderr != "" || len(skills.asked()) != 1 {
			t.Fatalf("err = %v, stdout = %q, stderr = %q, Skills asked %d times; want the push let through after one question",
				err, stdout, stderr, len(skills.asked()))
		}
	})
}

// TestPreToolUse_aCloudPushIsRefusedWhenOriginHasMoreThanOnePushURL checks that a push is refused
// before Skills is asked when git would push to more than one URL: two remote.origin.pushurl values,
// and two remote.origin.url values without a push URL. The reason gives the count and never a URL,
// which may carry a token. A single push URL, also one set apart from the fetch URL, goes on to
// Skills.
func TestPreToolUse_aCloudPushIsRefusedWhenOriginHasMoreThanOnePushURL(t *testing.T) {
	other := "https://x-access-token:" + pushToken + "@github.com/someone/other.git"
	for name, tc := range map[string]struct {
		prepare func(t *testing.T, repo string)
		want    string
	}{
		"two push URLs": {func(t *testing.T, repo string) {
			gitIn(t, repo, "remote", "set-url", "--add", "--push", "origin", "https://github.com/someone/private.git")
			gitIn(t, repo, "remote", "set-url", "--add", "--push", "origin", other)
		}, "git config gives origin 2 push URLs, and git push pushes to all of them while Skills is asked about the first"},
		"two URLs without a push URL": {func(t *testing.T, repo string) {
			gitIn(t, repo, "remote", "set-url", "--add", "origin", other)
		}, "git config gives origin 2 push URLs, and git push pushes to all of them while Skills is asked about the first"},
		"one push URL apart from the fetch URL": {func(t *testing.T, repo string) {
			gitIn(t, repo, "remote", "set-url", "--push", "origin", "https://github.com/someone/private.git")
		}, ""},
	} {
		t.Run(name, func(t *testing.T) {
			repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
			t.Setenv(machine.EnvRemote, "true")
			tc.prepare(t, repo)

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push origin HEAD"))

			reason, asked := refusalOf(t, stdout), len(skills.asked())
			switch {
			case err != nil || stderr != "":
				t.Fatalf("err = %v, stderr = %q", err, stderr)
			case tc.want == "" && (reason != "" || asked != 1):
				t.Fatalf("reason = %q, Skills asked %d times; want the push let through after one question", reason, asked)
			case tc.want != "" && (reason != "This push is refused before Skills is asked: "+tc.want || asked != 0):
				t.Fatalf("reason = %q, Skills asked %d times; want %q without asking", reason, asked, tc.want)
			case strings.Contains(reason, pushToken) || strings.Contains(reason, "github.com"):
				t.Fatalf("the reason names a URL: %q", reason)
			}
		})
	}
}

// TestPreToolUse_leavesThePolicySentinelOnlyWhereTheCloudMarkerIs checks that the PreToolUse hook
// leaves the policy sentinel before a tool call, which oba skills agent-run start looks for, in an
// environment with the cloud marker only: a run that is cloud only by CLAUDE_CODE_REMOTE and a
// laptop get no file, since nothing there installs or checks the cloud policy.
func TestPreToolUse_leavesThePolicySentinelOnlyWhereTheCloudMarkerIs(t *testing.T) {
	for name, tc := range map[string]struct {
		mode func(t *testing.T)
		want bool
	}{
		"cloud by the marker":   {cloudModes["by the marker"], true},
		"cloud by the variable": {cloudModes["by the variable"], false},
		"a laptop":              {func(*testing.T) {}, false},
	} {
		t.Run(name, func(t *testing.T) {
			repo, _ := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
			tc.mode(t)

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "oba skills agent-run start --id run-1"))

			if err != nil || refusalOf(t, stdout) != "" || stderr != "" {
				t.Fatalf("err = %v, stdout = %q, stderr = %q; want the call let through", err, stdout, stderr)
			}
			if loaded, err := machine.PolicyLoaded(); loaded != tc.want || err != nil {
				t.Fatalf("PolicyLoaded() = %v, %v; want %v", loaded, err, tc.want)
			}
		})
	}
}

// TestPreToolUse_aCloudPushIsRefusedWhenGitConfigChangesWhatItSends checks the git config a push
// without a refspec follows: a remote.origin.push refspec, a mirroring origin, a push.default that
// may push other branches, and a push remote other than origin for the branch or for every branch
// are each refused before Skills is asked. The values that send main to origin, simple, current and
// the upstream remote origin that git push -u records, let the push go on to Skills.
func TestPreToolUse_aCloudPushIsRefusedWhenGitConfigChangesWhatItSends(t *testing.T) {
	for name, tc := range map[string]struct {
		config [][2]string
		want   string
	}{
		"a remote.origin.push refspec": {[][2]string{{"remote.origin.push", "HEAD:refs/heads/other"}},
			"git config sets remote.origin.push, which makes git push send refs the command does not name"},
		"a mirroring origin": {[][2]string{{"remote.origin.mirror", "true"}},
			"git config sets remote.origin.mirror, which makes git push mirror every ref"},
		"push.default matching": {[][2]string{{"push.default", "matching"}},
			"git config sets push.default to matching, which may push other branches than main"},
		"push.default upstream": {[][2]string{{"push.default", "upstream"}},
			"git config sets push.default to upstream, which may push other branches than main"},
		"a push remote for every branch": {[][2]string{{"remote.pushDefault", "upstream"}},
			"git config sends a push of main to a remote other than origin"},
		"a push remote for the branch": {[][2]string{{"branch.main.pushRemote", "upstream"}},
			"git config sends a push of main to a remote other than origin"},
		"another upstream remote": {[][2]string{{"branch.main.remote", "upstream"}},
			"git config sends a push of main to a remote other than origin"},
		"the values that send main to origin": {[][2]string{{"push.default", "simple"}, {"branch.main.remote", "origin"},
			{"remote.pushDefault", "origin"}, {"remote.origin.mirror", "false"}, {"branch.other.remote", "upstream"}}, ""},
		"push.default current": {[][2]string{{"push.default", "current"}}, ""},
	} {
		t.Run(name, func(t *testing.T) {
			repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
			t.Setenv(machine.EnvRemote, "true")
			for _, entry := range tc.config {
				gitIn(t, repo, "config", entry[0], entry[1])
			}

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push"))

			reason, asked := refusalOf(t, stdout), len(skills.asked())
			switch {
			case err != nil || stderr != "":
				t.Fatalf("err = %v, stderr = %q", err, stderr)
			case tc.want == "" && (reason != "" || asked != 1):
				// A config that sends main to origin leaves the decision to Skills, which allows it here.
				t.Fatalf("reason = %q, Skills asked %d times; want the push let through after one question", reason, asked)
			case tc.want != "" && (reason != "This push is refused before Skills is asked: "+tc.want || asked != 0):
				t.Fatalf("reason = %q, Skills asked %d times; want %q without asking", reason, asked, tc.want)
			}
		})
	}
}

// TestIsAgentConfigPath_matchesThePathsOfTheApproval checks the agent configuration paths against
// the list of AgentConfigPathMatcher in the API: the top-level .github, the .agents, .claude,
// .skills and .codex folders at any depth, the folder itself included, and the instruction and MCP
// files in any folder, all in any letter case; and nothing else, a .github below the root or a
// name that only starts like one included.
func TestIsAgentConfigPath_matchesThePathsOfTheApproval(t *testing.T) {
	for path, want := range map[string]bool{
		".github/workflows/ci.yml":     true,
		".GitHub/CODEOWNERS":           true,
		".agents/skills/a/SKILL.md":    true,
		"projects/x/.Agents/rule.md":   true,
		".claude":                      true,
		".claude/settings.json":        true,
		"app/.CLAUDE/commands/x.md":    true,
		".skills/current":              true,
		".codex":                       true,
		".codex/hooks.json":            true,
		".Codex/config.toml":           true,
		"tools/.codex/x":               true,
		"AGENTS.md":                    true,
		"docs/Claude.md":               true,
		"CLAUDE.local.md":              true,
		"tools/.MCP.json":              true,
		"":                             false,
		"src/main.go":                  false,
		"docs/.github/workflows/x.yml": false,
		".githubx/x":                   false,
		".codex-old":                   false,
		"agents.md.bak":                false,
		"claude/settings.json":         false,
		"README.md":                    false,
	} {
		if got := isAgentConfigPath(path); got != want {
			t.Errorf("isAgentConfigPath(%q) = %v, want %v", path, got, want)
		}
	}
}

// TestPreToolUse_aCloudPushThatChangesAgentConfigurationIsRefusedWithoutAskingSkills checks the
// commits of a push against origin's default branch: a commit that adds agent configuration in
// another letter case, below a folder, in a file whose name git would quote, or that moves such a
// file away, is refused before Skills is asked, and the reason names the path. A commit that changes
// other files goes on to Skills.
func TestPreToolUse_aCloudPushThatChangesAgentConfigurationIsRefusedWithoutAskingSkills(t *testing.T) {
	for name, tc := range map[string]struct {
		change func(t *testing.T, repo string)
		want   string
	}{
		"a mixed-case settings file": {func(t *testing.T, repo string) {
			commitFile(t, repo, ".Claude/settings.json", "{}")
		}, ".Claude/settings.json"},
		"a workflow": {func(t *testing.T, repo string) {
			commitFile(t, repo, ".github/workflows/build.yml", "on: push\n")
		}, ".github/workflows/build.yml"},
		"instructions below a folder": {func(t *testing.T, repo string) {
			commitFile(t, repo, "projects/app/Agents.md", "rules\n")
		}, "projects/app/Agents.md"},
		"a name git would quote": {func(t *testing.T, repo string) {
			commitFile(t, repo, ".claude/r\u00e8gle.md", "rules\n")
		}, ".claude/r\u00e8gle.md"},
		"a settings file moved away": {func(t *testing.T, repo string) {
			// The file reaches the default branch first, so only the move is this branch's change.
			commitFile(t, repo, ".claude/settings.json", "{}")
			gitIn(t, repo, "update-ref", "refs/remotes/origin/main", "HEAD")
			gitIn(t, repo, "mv", ".claude/settings.json", "settings.json")
			gitIn(t, repo, "commit", "-q", "-m", "move")
		}, ".claude/settings.json"},
	} {
		t.Run(name, func(t *testing.T) {
			repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
			t.Setenv(machine.EnvRemote, "true")
			tc.change(t, repo)

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push origin HEAD"))

			want := "This push is refused before Skills is asked: its commits change agent configuration, " +
				"which only a person may change: " + tc.want
			if reason := refusalOf(t, stdout); err != nil || stderr != "" || reason != want {
				t.Fatalf("err = %v, stderr = %q, reason = %q; want %q", err, stderr, reason, want)
			}
			if asked := skills.asked(); len(asked) != 0 {
				t.Fatalf("Skills was asked %v, want never", asked)
			}
		})
	}

	t.Run("other files go on to Skills", func(t *testing.T) {
		repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
		t.Setenv(machine.EnvRemote, "true")
		commitFile(t, repo, "src/claude/agents.go", "package agents\n")

		stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push origin HEAD"))

		if err != nil || stdout != "" || stderr != "" || len(skills.asked()) != 1 {
			t.Fatalf("err = %v, stdout = %q, stderr = %q, Skills asked %d times; want the push let through after one question",
				err, stdout, stderr, len(skills.asked()))
		}
	})
}

// TestPreToolUse_aCloudPushWithoutAMergeBaseIsRefused checks that a push whose changes cannot be
// told apart from the default branch's is refused before Skills is asked: a checkout that records no
// default branch of origin, and a branch that shares no history with it.
func TestPreToolUse_aCloudPushWithoutAMergeBaseIsRefused(t *testing.T) {
	for name, prepare := range map[string]func(t *testing.T, repo string){
		"no default branch of origin": func(t *testing.T, repo string) {
			gitIn(t, repo, "symbolic-ref", "--delete", "refs/remotes/origin/HEAD")
		},
		"no shared history": func(t *testing.T, repo string) {
			gitIn(t, repo, "checkout", "-q", "--orphan", "main-2")
			gitIn(t, repo, "commit", "-q", "--allow-empty", "-m", "unrelated")
			gitIn(t, repo, "branch", "-q", "-D", "main")
			gitIn(t, repo, "branch", "-q", "-m", "main")
		},
	} {
		t.Run(name, func(t *testing.T) {
			repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
			t.Setenv(machine.EnvRemote, "true")
			prepare(t, repo)

			stdout, stderr, err := runHook(t, "pre-tool-use", bashCall(repo, "git push origin HEAD"))

			want := "This push is refused before Skills is asked: the hook cannot tell what its commits change: list the changes of this branch " +
				"against the default branch of origin (refs/remotes/origin/HEAD) in "
			if reason := refusalOf(t, stdout); err != nil || stderr != "" || !strings.HasPrefix(reason, want) {
				t.Fatalf("err = %v, stderr = %q, reason = %q; want it to start with %q", err, stderr, reason, want)
			}
			if asked := skills.asked(); len(asked) != 0 {
				t.Fatalf("Skills was asked %v, want never", asked)
			}
		})
	}
}

// commitFile writes content to the file at the slash-separated path in repo, creating its folders,
// and commits it.
func commitFile(t *testing.T, repo, path, content string) {
	t.Helper()
	file := filepath.Join(repo, filepath.FromSlash(path))
	if err := os.MkdirAll(filepath.Dir(file), 0o700); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(file, []byte(content), 0o600); err != nil {
		t.Fatal(err)
	}
	gitIn(t, repo, "add", "--", path)
	gitIn(t, repo, "commit", "-q", "-m", "add "+path)
}

// failingWriter refuses every write, as a closed stdout does.
type failingWriter struct{}

func (failingWriter) Write([]byte) (int, error) { return 0, errors.New("stdout is closed") }

// TestPreToolUse_aRefusalThatCannotBeWrittenExitsWith2 checks that a refusal still blocks the call
// when its JSON decision cannot be written: the hook names the reason and the write error on
// stderr and returns exit status 2, which Claude Code reads as a refusal, instead of exiting 0 with
// no decision, which would let the push run.
func TestPreToolUse_aRefusalThatCannotBeWrittenExitsWith2(t *testing.T) {
	repo, skills := setupPush(t, http.StatusOK, allowanceBody(true, client.PushReasonOwnRun, 0, 10))
	t.Setenv(machine.EnvRemote, "true")
	var stderr bytes.Buffer

	err := Run(context.Background(), "pre-tool-use",
		strings.NewReader(skillstest.HookEvent(t, bashCall(repo, "git push --all origin"))), failingWriter{}, &stderr)

	var exit *exitcode.Error
	if !errors.As(err, &exit) || exit.Code != 2 {
		t.Fatalf("err = %v, want exit status 2", err)
	}
	want := "oba skills hook: This push is refused before Skills is asked: it sets the option --all of git push. "
	if got := stderr.String(); !strings.HasPrefix(got, want) || !strings.HasSuffix(got, " (the refusal could not be written: stdout is closed)\n") {
		t.Fatalf("stderr = %q, want the reason and the write error", got)
	}
	if asked := skills.asked(); len(asked) != 0 {
		t.Fatalf("Skills was asked %v, want never", asked)
	}
}
