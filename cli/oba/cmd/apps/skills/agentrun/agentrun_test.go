package agentrun

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strconv"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/agentrun"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

// TestStartNeedsASessionBeforeAnyCall checks that start without --session-id fails on the flag
// before it calls Skills, so a run is never started without the session that works on it.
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

// TestRunCommandsStopOnConflict checks that start, finish and fail answered with an agent work
// conflict exit with the run-stopped status and print Skills' code and message, so the session knows
// to stop working on the run.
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

// TestStartStopsWhenTheDutyNoLongerWantsTheRun checks that a start Skills refuses because the run's
// duty is stopped, paused or given to another agent exits with the run-stopped status, 4, and
// prints Skills' code and message and no brief.
func TestStartStopsWhenTheDutyNoLongerWantsTheRun(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+startPath, http.StatusConflict,
		`{"success":false,"error":{"code":"KAY_AGW_052","message":"The run was cancelled."}}`)

	out, errOut, err := run(t, "agent-run", "start", "--id", idRun, "--session-id", "s")
	if code := exitCode(err); code != 4 {
		t.Fatalf("exit %d (%v), want 4", code, err)
	}
	if out != "" || errOut != "Error: KAY_AGW_052: The run was cancelled.\n" {
		t.Errorf("stdout %q, stderr %q", out, errOut)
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
	api.Respond("POST "+failPath, http.StatusOK, strings.Replace(runJSON, `"state":"QUEUED"`, `"state":"FAILED","failureReason":"NEEDS_INPUT"`, 1))

	if _, _, err := run(t, "agent-run", "next"); err != nil {
		t.Fatal(err)
	}
	if _, _, err := run(t, "agent-run", "fail", "--id", idRun, "--reason", "NEEDS_INPUT"); err != nil {
		t.Fatal(err)
	}
	reqs := api.Requests()
	if len(reqs) != 2 {
		t.Fatalf("requests = %+v, want next and fail only", reqs)
	}
	for _, req := range reqs {
		if req.Auth != "Bearer "+machineToken || req.Org != "" {
			t.Errorf("%s %s sent Authorization %q and organization %q", req.Method, req.Path, req.Auth, req.Org)
		}
	}
}

// Skills refuses a machine token that is unknown, revoked or expired; 'oba login' cannot fix that,
// so the error names the machine token and where it is set.
func TestMachineTokenRefusalNamesTheMachineToken(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+runsPath+"/next", http.StatusUnauthorized, refusedJSON)

	_, _, err := run(t, "agent-run", "next")
	if err == nil || !strings.HasPrefix(err.Error(), "KAY_SEC_003: Skills refused the machine token") ||
		!strings.Contains(err.Error(), "SKILLS_RECORDER_TOKEN") {
		t.Fatalf("got %v", err)
	}
	if exitCode(err) != 1 {
		t.Errorf("exit %d", exitCode(err))
	}
}

// TestPlanRefusesAnOversizePlanBeforeSending checks that plan refuses a plan one UTF-16 code unit
// over the API's limit, counted as the API counts it, and calls Skills not at all.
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

// TestPlanSendsTheTextAndScope checks that plan sends the repository, the plan text as written and
// the scope file's paths trimmed and without blank lines, and prints the stored version and its
// review state.
func TestPlanSendsTheTextAndScope(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+planPath, http.StatusCreated,
		`{"data":{"id":"p1","planId":"pl1","versionNumber":2,"sha256":"`+agentrun.SHA256("Change the exporter.\n")+`","reviewState":"OPEN"}}`)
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
	if !strings.HasPrefix(out, "Plan version 2 stored (review OPEN), sha256 ") {
		t.Errorf("output = %q", out)
	}
}

// TestPlanWithoutScopeFileSendsAnEmptyScope checks that plan without --scope-file, and with a scope
// file of blank lines, sends "fileScope":[] and never null: the API takes an empty scope for a
// drill ticket and refuses a missing one.
func TestPlanWithoutScopeFileSendsAnEmptyScope(t *testing.T) {
	blank := writeFile(t, "scope.txt", "\n  \n")
	for name, extra := range map[string][]string{"no flag": nil, "blank file": {"--scope-file", blank}} {
		t.Run(name, func(t *testing.T) {
			api := newAPI(t)
			api.Respond("POST "+planPath, http.StatusCreated,
				`{"data":{"id":"p1","planId":"pl1","versionNumber":1,"sha256":"`+agentrun.SHA256("Run the drill.\n")+`","reviewState":"OPEN"}}`)
			plan := writeFile(t, "plan.md", "Run the drill.\n")

			args := append([]string{"agent-run", "plan", "--id", idRun, "--file", plan, "--repository", "korurlabs/sandbox"}, extra...)
			if _, _, err := run(t, args...); err != nil {
				t.Fatal(err)
			}
			want := `{"repository":"korurlabs/sandbox","content":"Run the drill.\n","fileScope":[]}`
			if body := api.Request("POST " + planPath).Body; body != want {
				t.Errorf("body = %s\nwant   %s", body, want)
			}
		})
	}
}

// TestNextWhenNoneIsQueued checks that next, when Skills answers 204 because no run is queued, says
// so and prints null with --json.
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

// TestNextPrintsTheRunAndHowToStartIt checks that next prints the queued run's id, kind, ticket,
// state and workflow with the command that starts it, and that --json keeps the run as Skills sent
// it, a null releaseNumber included.
func TestNextPrintsTheRunAndHowToStartIt(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+runsPath+"/next", http.StatusOK, runJSON)
	flush := captureJSON(t)

	out, _, err := run(t, "agent-run", "next")
	if err != nil {
		t.Fatal(err)
	}
	want := "Run " + idRun + " (BUILD) on ticket " + idTicket + " is QUEUED.\n" +
		"Workflow: " + buildWorkflow + "\n" +
		"Start it with: oba skills agent-run start --id " + idRun + "\n"
	if out != want {
		t.Errorf("output = %q\nwant     %q", out, want)
	}
	var got map[string]any
	if err := json.Unmarshal([]byte(flush()), &got); err != nil || got["id"] != idRun || got["kind"] != "BUILD" ||
		got["workflowPath"] != buildWorkflow {
		t.Errorf("--json = %v (%v)", got, err)
	}
	if release, sent := got["releaseNumber"]; !sent || release != nil {
		t.Errorf("--json releaseNumber = %v (present %v), want null as Skills sent it", release, sent)
	}
}

// TestNextPrintsADutyRunWithoutATicket checks that next prints a duty run without a ticket or a
// workflow, which only its brief names, and that --json keeps both null as Skills sent them.
func TestNextPrintsADutyRunWithoutATicket(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+runsPath+"/next", http.StatusOK, dutyRunJSON)
	flush := captureJSON(t)

	out, _, err := run(t, "agent-run", "next")
	if err != nil {
		t.Fatal(err)
	}
	want := "Run " + idRun + " (DUTY) is QUEUED.\n" +
		"Start it with: oba skills agent-run start --id " + idRun + "\n"
	if out != want {
		t.Errorf("output = %q\nwant     %q", out, want)
	}
	var got map[string]any
	if err := json.Unmarshal([]byte(flush()), &got); err != nil || got["id"] != idRun || got["kind"] != "DUTY" {
		t.Errorf("--json = %v (%v)", got, err)
	}
	for _, field := range []string{"ticketId", "workflowPath"} {
		if value, sent := got[field]; !sent || value != nil {
			t.Errorf("--json %s = %v (present %v), want null as Skills sent it", field, value, sent)
		}
	}
}

// TestFinishSendsTheBodyOnlyWithAPullRequest checks that finish sends no body without --pr-url and
// the pull request URL with it, and prints the finished run with its workflow and config release.
func TestFinishSendsTheBodyOnlyWithAPullRequest(t *testing.T) {
	route := "POST " + runsPath + "/" + idRun + "/finish"
	done := strings.NewReplacer(`"QUEUED"`, `"SUCCEEDED"`, `"releaseNumber":null`, `"releaseNumber":3`).Replace(runJSON)

	api := newAPI(t)
	api.Respond(route, http.StatusOK, done)
	out, _, err := run(t, "agent-run", "finish", "--id", idRun)
	if want := "Run " + idRun + " is SUCCEEDED.\nWorkflow: " + buildWorkflow + "\nConfig release: 3\n"; err != nil || out != want {
		t.Fatalf("output %q, err %v, want %q", out, err, want)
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

// TestFailSendsTheReasonAndDetail checks that fail sends --reason and --detail as the body and
// prints the failed run with its reason and workflow.
func TestFailSendsTheReasonAndDetail(t *testing.T) {
	route := "POST " + failPath
	api := newAPI(t)
	api.Respond(route, http.StatusOK, strings.Replace(runJSON, `"state":"QUEUED"`, `"state":"FAILED","failureReason":"NEEDS_INPUT"`, 1))

	out, _, err := run(t, "agent-run", "fail", "--id", idRun, "--reason", "NEEDS_INPUT", "--detail", "Which export format?")
	if err != nil {
		t.Fatal(err)
	}
	if body := api.Request(route).Body; body != `{"reason":"NEEDS_INPUT","detail":"Which export format?"}` {
		t.Errorf("body = %s", body)
	}
	if out != "Run "+idRun+" is FAILED (NEEDS_INPUT).\nWorkflow: "+buildWorkflow+"\n" {
		t.Errorf("output = %q", out)
	}
}

// In a cloud run the VM holds no credential: the proxy adds the agent's machine token, so neither
// SKILLS_RECORDER_TOKEN, nor the stored session, nor OBA_TOKEN may sign a call.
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

// TestCloudRunNamesTheNetworkSecretWhenRefused checks that a 401 in a cloud run names the network
// secret of the environment and how to fix it, since there the proxy adds the token, and exits 1.
func TestCloudRunNamesTheNetworkSecretWhenRefused(t *testing.T) {
	api := newCloudAPI(t)
	api.Respond("GET "+runsPath+"/next", http.StatusUnauthorized, refusedJSON)

	_, _, err := run(t, "agent-run", "next")
	if err == nil || !strings.Contains(err.Error(), "KAY_SEC_003: Skills refused the network secret of this environment for 127.0.0.1") ||
		!strings.Contains(err.Error(), "set a valid machine token as the network secret") {
		t.Fatalf("got %v", err)
	}
	if exitCode(err) != 1 {
		t.Errorf("exit %d", exitCode(err))
	}
}

// TestCloudRunRefusesAnUnencryptedAPI checks that a cloud run refuses an http API URL that is not
// loopback before any call, so the proxy never adds the network secret to an unencrypted request.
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

// The proxy adds the network secret by host, and a followed redirect would carry the body of a
// run call to another place. A cloud run follows none: the 3xx answer itself is the refusal.
func TestCloudRunFollowsNoRedirect(t *testing.T) {
	var elsewhere atomic.Int32
	brief := briefJSON(t, buildWorkflow)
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
