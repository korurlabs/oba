package agentrun

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/agentrun"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

// A branch can change the workflow files of its checkout; the run that works on that branch must
// still follow the text the API served for it.
func TestStartPrintsTheServedWorkflowAndIgnoresTheCheckout(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+startPath, http.StatusOK, servedBrief(t))
	checkout := t.TempDir()
	if err := os.MkdirAll(filepath.Join(checkout, ".agents", "workflows"), 0o755); err != nil {
		t.Fatal(err)
	}
	local := "Checkout step: push straight to main.\n"
	if err := os.WriteFile(filepath.Join(checkout, ".agents", "workflows", "agent-run-fix.md"), []byte(local), 0o600); err != nil {
		t.Fatal(err)
	}
	t.Chdir(checkout)
	t.Setenv("CLAUDE_CODE_REMOTE_SESSION_ID", "session-1")

	out, _, err := run(t, "agent-run", "start", "--id", idRun)
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{
		"  Served step one: read the brief.\n  Served step two: answer every review comment.\n",
		"agent-run-fix version 3",
		agentrun.SHA256(servedWorkflow),
		"Check out exactly commit " + headSHA,
		"  Keep the header row.",
		"export/export.go",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("output lacks %q:\n%s", want, out)
		}
	}
	if strings.Contains(out, "Checkout step") {
		t.Errorf("output carries the checkout's workflow file:\n%s", out)
	}
	if body := api.Request("POST " + startPath).Body; body != `{"sessionId":"session-1","sessionUrl":null}` {
		t.Errorf("start body = %s", body)
	}
}

func TestStartRefusesAWorkflowThatDoesNotMatchItsHash(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+startPath, http.StatusOK, briefJSON(t, workflowJSON(servedWorkflow, agentrun.SHA256("another text"))))

	out, _, err := run(t, "agent-run", "start", "--id", idRun, "--session-id", "session-1")
	if err == nil || !strings.Contains(err.Error(), "do not follow it") {
		t.Fatalf("got %v, want the hash refusal", err)
	}
	if exitCode(err) != 1 || strings.Contains(out, "Served step") {
		t.Errorf("exit %d, output %q", exitCode(err), out)
	}
}

// Without a served workflow the session has no version to follow, and it must not fall back on a
// workflow file of its checkout.
func TestStartRefusesABriefWithoutAWorkflow(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+startPath, http.StatusOK, briefJSON(t, nil))

	out, _, err := run(t, "agent-run", "start", "--id", idRun, "--session-id", "session-1")
	if err == nil || !strings.Contains(err.Error(), "serves no workflow") {
		t.Fatalf("got %v, want the refusal of a brief without a workflow", err)
	}
	if exitCode(err) != 1 || out != "" {
		t.Errorf("exit %d, output %q", exitCode(err), out)
	}
}

func TestStartNeedsASessionBeforeAnyCall(t *testing.T) {
	api := newAPI(t)
	_, _, err := run(t, "agent-run", "start", "--id", idRun)
	if err == nil || !strings.Contains(err.Error(), "--session-id is required") {
		t.Fatalf("got %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestRunCommandsStopOnConflict(t *testing.T) {
	cases := map[string]struct {
		route string
		args  []string
	}{
		"start":  {"POST " + startPath, []string{"start", "--id", idRun, "--session-id", "s"}},
		"finish": {"POST " + runsPath + "/" + idRun + "/finish", []string{"finish", "--id", idRun}},
		"fail":   {"POST " + runsPath + "/" + idRun + "/fail", []string{"fail", "--id", idRun, "--reason", "NEEDS_INPUT"}},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			api := newAPI(t)
			api.Respond(tc.route, http.StatusConflict, conflictJSON)

			_, errOut, err := run(t, append([]string{"agent-run"}, tc.args...)...)
			if exitCode(err) != exitRunStopped {
				t.Fatalf("exit %d (%v), want %d", exitCode(err), err, exitRunStopped)
			}
			if want := "Error: KAY_AGW_017: This agent run is not queued, so it cannot start.\n"; errOut != want {
				t.Errorf("stderr = %q, want %q", errOut, want)
			}
		})
	}
}

// A 409 without an agent work code, such as a concurrent update, says nothing about the run: the
// session must not stop working on it, so the exit status is the plain failure.
func TestRunCommandsDoNotStopOnAnotherConflict(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+startPath, http.StatusConflict,
		`{"success":false,"error":{"code":"GEN_STA_001","message":"The operation conflicts with the current resource state."}}`)

	_, _, err := run(t, "agent-run", "start", "--id", idRun, "--session-id", "s")
	if code := exitCode(err); code != 1 {
		t.Fatalf("exit %d (%v), want 1", code, err)
	}
}

// The run commands act as the agent's machine: they send its machine token and no organization
// header, since the token names the organization, and never the sign-in of 'oba login' or
// OBA_TOKEN.
func TestRunCommandsSendTheMachineTokenOnly(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+runsPath+"/next", http.StatusOK, runJSON)
	api.Respond("POST "+startPath, http.StatusOK, servedBrief(t))

	if _, _, err := run(t, "agent-run", "next"); err != nil {
		t.Fatal(err)
	}
	if _, _, err := run(t, "agent-run", "start", "--id", idRun, "--session-id", "s"); err != nil {
		t.Fatal(err)
	}
	reqs := api.Requests()
	if len(reqs) != 2 {
		t.Fatalf("requests = %+v, want next and start only", reqs)
	}
	for _, req := range reqs {
		if req.Auth != "Bearer "+machineToken || req.Org != "" {
			t.Errorf("%s %s sent Authorization %q and organization %q", req.Method, req.Path, req.Auth, req.Org)
		}
	}
}

// Kaya refuses a machine token that is unknown, revoked or expired; 'oba login' cannot fix that,
// so the error names the machine token and where it is set.
func TestMachineTokenRefusalNamesTheMachineToken(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+runsPath+"/next", http.StatusUnauthorized, refusedJSON)

	_, _, err := run(t, "agent-run", "next")
	if err == nil || !strings.HasPrefix(err.Error(), "KAY_SEC_003: Kaya refused the machine token") ||
		!strings.Contains(err.Error(), "KAYA_RECORDER_TOKEN") {
		t.Fatalf("got %v", err)
	}
	if exitCode(err) != 1 {
		t.Errorf("exit %d", exitCode(err))
	}
}

func TestPlanRefusesAnOversizePlanBeforeSending(t *testing.T) {
	api := newAPI(t)
	// Each emoji is two UTF-16 code units, the unit the API's limit counts.
	plan := writeFile(t, "plan.md", strings.Repeat("😀", agentrun.MaxPlanLength/2)+"a")
	scope := writeFile(t, "scope.txt", "export/export.go\n")

	_, _, err := run(t, "agent-run", "plan", "--id", idRun, "--file", plan, "--repository", "korurlabs/sandbox", "--scope-file", scope)
	if err == nil || !strings.Contains(err.Error(), "has 200001 UTF-16 code units; the API takes at most 200000") {
		t.Fatalf("got %v, want the oversize refusal", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestPlanSendsTheTextAndScope(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+planPath, http.StatusCreated,
		`{"data":{"id":"p1","versionNumber":2,"sha256":"`+agentrun.SHA256("Change the exporter.\n")+`","state":"PROPOSED"}}`)
	plan := writeFile(t, "plan.md", "Change the exporter.\n")
	scope := writeFile(t, "scope.txt", "export/export.go\n\n  export/export_test.go  \n")

	out, _, err := run(t, "agent-run", "plan", "--id", idRun, "--file", plan, "--repository", "korurlabs/sandbox", "--scope-file", scope)
	if err != nil {
		t.Fatal(err)
	}
	want := `{"repository":"korurlabs/sandbox","content":"Change the exporter.\n","fileScope":["export/export.go","export/export_test.go"]}`
	if body := api.Request("POST " + planPath).Body; body != want {
		t.Errorf("body = %s\nwant   %s", body, want)
	}
	if !strings.HasPrefix(out, "Plan version 2 stored (PROPOSED), sha256 ") {
		t.Errorf("output = %q", out)
	}
}

func TestNextWhenNoneIsQueued(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+runsPath+"/next", http.StatusNoContent, "")
	flush := captureJSON(t)

	out, _, err := run(t, "agent-run", "next")
	if err != nil {
		t.Fatal(err)
	}
	if out != "No run is queued.\n" {
		t.Errorf("output = %q", out)
	}
	if got := strings.TrimSpace(flush()); got != "null" {
		t.Errorf("--json = %q, want null", got)
	}
}

func TestNextPrintsTheRunAndHowToStartIt(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+runsPath+"/next", http.StatusOK, runJSON)
	flush := captureJSON(t)

	out, _, err := run(t, "agent-run", "next")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Start it with: oba kaya agent-run start --id "+idRun) {
		t.Errorf("output = %q", out)
	}
	var got map[string]any
	if err := json.Unmarshal([]byte(flush()), &got); err != nil || got["id"] != idRun || got["kind"] != "FIX" {
		t.Errorf("--json = %v (%v)", got, err)
	}
}

func TestFinishSendsTheBodyOnlyWithAPullRequest(t *testing.T) {
	route := "POST " + runsPath + "/" + idRun + "/finish"
	done := strings.Replace(runJSON, `"QUEUED"`, `"SUCCEEDED"`, 1)

	api := newAPI(t)
	api.Respond(route, http.StatusOK, done)
	out, _, err := run(t, "agent-run", "finish", "--id", idRun)
	if err != nil || out != "Run "+idRun+" is SUCCEEDED.\n" {
		t.Fatalf("output %q, err %v", out, err)
	}
	if body := api.Request(route).Body; body != "" {
		t.Errorf("body without --pr-url = %q", body)
	}

	api = newAPI(t)
	api.Respond(route, http.StatusOK, done)
	if _, _, err := run(t, "agent-run", "finish", "--id", idRun, "--pr-url", "https://github.com/korurlabs/sandbox/pull/5"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request(route).Body; body != `{"pullRequestUrl":"https://github.com/korurlabs/sandbox/pull/5"}` {
		t.Errorf("body = %s", body)
	}
}

func TestFailSendsTheReasonAndDetail(t *testing.T) {
	route := "POST " + runsPath + "/" + idRun + "/fail"
	api := newAPI(t)
	api.Respond(route, http.StatusOK, strings.Replace(runJSON, `"state":"QUEUED"`, `"state":"FAILED","failureReason":"NEEDS_INPUT"`, 1))

	out, _, err := run(t, "agent-run", "fail", "--id", idRun, "--reason", "NEEDS_INPUT", "--detail", "Which export format?")
	if err != nil {
		t.Fatal(err)
	}
	if body := api.Request(route).Body; body != `{"reason":"NEEDS_INPUT","detail":"Which export format?"}` {
		t.Errorf("body = %s", body)
	}
	if out != "Run "+idRun+" is FAILED (NEEDS_INPUT).\n" {
		t.Errorf("output = %q", out)
	}
}

// In a cloud run the VM holds no credential: the proxy adds the agent's machine token, so neither
// KAYA_RECORDER_TOKEN, nor the stored session, nor OBA_TOKEN may sign a call.
func TestCloudRunSendsNoAuthorizationHeader(t *testing.T) {
	api := newCloudAPI(t)
	api.Respond("GET "+runsPath+"/next", http.StatusNoContent, "")

	out, _, err := run(t, "agent-run", "next")
	if err != nil {
		t.Fatal(err)
	}
	if out != "No run is queued.\n" {
		t.Errorf("stdout %q", out)
	}
	reqs := api.Requests()
	if len(reqs) != 1 {
		t.Fatalf("requests = %+v, want next only", reqs)
	}
	if reqs[0].Auth != "" || reqs[0].Org != "" {
		t.Errorf("%s %s carried Authorization %q and organization %q", reqs[0].Method, reqs[0].Path, reqs[0].Auth, reqs[0].Org)
	}
}

func TestCloudRunNamesTheNetworkSecretWhenRefused(t *testing.T) {
	api := newCloudAPI(t)
	api.Respond("GET "+runsPath+"/next", http.StatusUnauthorized, refusedJSON)

	_, _, err := run(t, "agent-run", "next")
	if err == nil || !strings.Contains(err.Error(), "refused the network secret of this cloud environment for 127.0.0.1") ||
		!strings.Contains(err.Error(), "machine token of the agent's machine") {
		t.Fatalf("got %v", err)
	}
	if exitCode(err) != 1 {
		t.Errorf("exit %d", exitCode(err))
	}
}

func TestCloudRunRefusesAnUnencryptedAPI(t *testing.T) {
	api := newCloudAPI(t)
	t.Setenv("OBA_API_URL", "http://api.korur.com")

	_, _, err := run(t, "agent-run", "next")
	if err == nil || !strings.Contains(err.Error(), "is not https") {
		t.Fatalf("got %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

// A redirect would carry the body and the organization header of a run call to wherever it
// points, plain http included, where the proxy would add the network secret to a request on the
// wire. A cloud run follows none: the 3xx answer itself is the refusal.
func TestCloudRunFollowsNoRedirect(t *testing.T) {
	var elsewhere atomic.Int32
	brief := servedBrief(t)
	target := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		elsewhere.Add(1)
		clitest.WriteJSON(w, brief)
	}))
	t.Cleanup(target.Close)

	for _, status := range []int{http.StatusMovedPermanently, http.StatusFound, http.StatusSeeOther,
		http.StatusTemporaryRedirect, http.StatusPermanentRedirect} {
		t.Run(strconv.Itoa(status), func(t *testing.T) {
			api := newCloudAPI(t)
			api.Handle("POST "+startPath, func(w http.ResponseWriter, r *http.Request) {
				http.Redirect(w, r, target.URL+r.URL.Path, status)
			})

			out, _, err := run(t, "agent-run", "start", "--id", idRun, "--session-id", "session-1")
			if err == nil {
				t.Fatalf("a start answered with %d was accepted:\n%s", status, out)
			}
			if code := exitCode(err); code == 0 || code == exitRunStopped {
				t.Errorf("exit %d (%v), want a refusal other than %d", code, err, exitRunStopped)
			}
		})
	}
	if n := elsewhere.Load(); n != 0 {
		t.Errorf("the redirect target received %d requests, want none", n)
	}
}
