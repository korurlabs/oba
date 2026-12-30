package hook

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/capture"
	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/skillstest"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

const (
	gateSession = "11111111-aaaa-4bbb-8ccc-0000000000a1"
	gatePlan    = "# Plan\n\n1. Build the gate.\n"
	gatePlanID  = "0b6f3c1e-1111-4222-8333-444455556666"
	gatePlanURL = "https://kaya.example/plans/0b6f3c1e-1111-4222-8333-444455556666"
)

// gateKaya serves the plan endpoints the gate calls: the session's plans, the plan feedback with
// its acknowledgement, and the approval given in the terminal.
type gateKaya struct {
	mu       sync.Mutex
	plans    []client.SessionPlan
	feedback []client.PlanFeedback
	// status is answered to the next calls in turn, before the plans; 200 once the list is used up.
	status     []int
	calls      []string
	acks       []map[string]any
	approvals  []map[string]any
	approveSay int
}

func (k *gateKaya) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	k.mu.Lock()
	defer k.mu.Unlock()
	k.calls = append(k.calls, r.Method+" "+r.URL.Path)
	if len(k.status) > 0 {
		status := k.status[0]
		k.status = k.status[1:]
		if status != http.StatusOK {
			w.WriteHeader(status)
			_, _ = w.Write([]byte(`{"success":false,"data":null,"error":{"code":"KAY_SEC_001","message":"refused"}}`))
			return
		}
	}
	var body map[string]any
	if r.Method == http.MethodPost {
		_ = json.NewDecoder(r.Body).Decode(&body)
	}
	switch {
	case r.Method == http.MethodGet && r.URL.Path == "/kaya/delivery/plans":
		_ = json.NewEncoder(w).Encode(map[string]any{"success": true, "data": k.plans})
	case r.Method == http.MethodGet && r.URL.Path == "/kaya/delivery/plan-feedback":
		_ = json.NewEncoder(w).Encode(map[string]any{"success": true, "data": k.feedback})
	case r.Method == http.MethodPost && r.URL.Path == "/kaya/delivery/plan-feedback/acks":
		k.acks = append(k.acks, body)
		_ = json.NewEncoder(w).Encode(map[string]any{"success": true, "data": map[string]any{"acknowledged": 1}})
	case r.Method == http.MethodPost && r.URL.Path == "/kaya/delivery/plans/"+gatePlanID+"/approval":
		k.approvals = append(k.approvals, body)
		if k.approveSay != 0 {
			w.WriteHeader(k.approveSay)
			_, _ = w.Write([]byte(`{"success":false,"data":null,"error":{"code":"KAY_PLN_007","message":"not open"}}`))
			return
		}
		approved := sessionPlan(2, client.ReviewApproved)
		_ = json.NewEncoder(w).Encode(map[string]any{"success": true, "data": approved})
	default:
		http.NotFound(w, r)
	}
}

func (k *gateKaya) seen() []string {
	k.mu.Lock()
	defer k.mu.Unlock()
	return append([]string(nil), k.calls...)
}

func sessionPlan(version int, state string) client.SessionPlan {
	return client.SessionPlan{PlanID: gatePlanID, Kind: "SESSION", PlanURL: gatePlanURL, LatestVersionNumber: version, ReviewState: state}
}

func gateFeedback(id, decision, comment string, version int) client.PlanFeedback {
	return client.PlanFeedback{
		ID: id, PlanID: gatePlanID, PlanURL: gatePlanURL, Kind: "SESSION", VersionNumber: version, LatestVersionNumber: version,
		SessionID: gateSession, ReviewerName: "Ada", Decision: decision, Comment: comment, CreatedAt: "2026-12-08T10:00:00Z",
	}
}

// gateEnv is a checkout on the repository list with a machine token, against kaya, with short
// bounds; where answers whether the queue and Kaya hold the plan, as the record hook and the
// sender would leave them.
func gateEnv(t *testing.T, kaya *gateKaya, where func() (queued, sent bool)) (repo, state string, flushes *[]flushCall) {
	t.Helper()
	repo, state = recordEnv(t, true)
	server := httptest.NewServer(kaya)
	t.Cleanup(server.Close)
	t.Setenv(config.EnvAPIURL, server.URL)
	t.Setenv(machine.EnvToken, "kyt_ok")
	flushes = fakeFlush(t, nil)
	savedState, savedShow, savedSendPoll, savedPoll, savedWindow := planState, planShowBound, planSendPoll, planPoll, planGateWindow
	planState = func(sessionID, text string) (bool, bool, error) {
		if sessionID != gateSession || text != gatePlan {
			t.Errorf("planState(%q, %q), want the gated session and plan", sessionID, text)
		}
		queued, sent := where()
		return queued, sent, nil
	}
	planShowBound, planSendPoll, planPoll, planGateWindow = time.Second, 10*time.Millisecond, 10*time.Millisecond, time.Second
	t.Cleanup(func() {
		planState, planShowBound, planSendPoll, planPoll, planGateWindow = savedState, savedShow, savedSendPoll, savedPoll, savedWindow
	})
	return repo, state, flushes
}

// sentPlan is a plan the record hook queued and the sender delivered.
func sentPlan() (queued, sent bool) { return true, true }

func gateInput() map[string]any {
	return map[string]any{"plan": gatePlan, "planFilePath": "/tmp/plans/plan.md"}
}

func runGate(t *testing.T, repo, event string, extra map[string]any) (stdout, stderr string) {
	t.Helper()
	fields := map[string]any{
		"hook_event_name": event, "session_id": gateSession, "cwd": repo, "tool_name": "ExitPlanMode", "tool_input": gateInput(),
	}
	for key, value := range extra {
		fields[key] = value
	}
	out, errOut, err := runHook(t, "plan-gate", fields)
	if err != nil {
		t.Fatalf("plan-gate returned %v; stderr: %s", err, errOut)
	}
	return out, errOut
}

// gateDecision is the gate's answer as Claude Code reads it.
type gateDecision struct {
	SystemMessage string `json:"systemMessage"`
	Output        *struct {
		Event             string         `json:"hookEventName"`
		Decision          string         `json:"permissionDecision"`
		Reason            string         `json:"permissionDecisionReason"`
		UpdatedInput      map[string]any `json:"updatedInput"`
		AdditionalContext string         `json:"additionalContext"`
	} `json:"hookSpecificOutput"`
}

func decode(t *testing.T, out string) gateDecision {
	t.Helper()
	var answer gateDecision
	if !oneLine(out) {
		t.Fatalf("answer = %q, want one JSON line", out)
	}
	if err := json.Unmarshal([]byte(out), &answer); err != nil {
		t.Fatalf("answer %q: %v", out, err)
	}
	return answer
}

func seedGate(t *testing.T, state string, approved bool) {
	t.Helper()
	entry := gatedPlan{PlanID: gatePlanID, PlanURL: gatePlanURL, Version: 2, Approved: approved}
	g := &gate{
		hash: planHash(gatePlan), path: filepath.Join(capture.SessionDir(state, gateSession), planGateFile),
		state: map[string]gatedPlan{},
	}
	if err := g.save(entry); err != nil {
		t.Fatal(err)
	}
}

func gateState(t *testing.T, state string) map[string]gatedPlan {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(capture.SessionDir(state, gateSession), planGateFile))
	if err != nil {
		t.Fatal(err)
	}
	entries := map[string]gatedPlan{}
	if err := json.Unmarshal(data, &entries); err != nil {
		t.Fatal(err)
	}
	return entries
}

func recorderLog(t *testing.T, state string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(state, capture.LogFile))
	if err != nil {
		t.Fatalf("recorder log: %v", err)
	}
	return string(data)
}

// assertFailedOpen checks that the gate decided nothing and said why, to the person and in the log.
func assertFailedOpen(t *testing.T, out, state, reason string) {
	t.Helper()
	answer := decode(t, out)
	if answer.Output != nil {
		t.Fatalf("answer = %s, want no decision", out)
	}
	if !strings.Contains(answer.SystemMessage, "Kaya plan review skipped") || !strings.Contains(answer.SystemMessage, reason) {
		t.Fatalf("systemMessage = %q, want the skip with %q", answer.SystemMessage, reason)
	}
	if log := recorderLog(t, state); !strings.Contains(log, reason) {
		t.Fatalf("recorder log = %q, want %q", log, reason)
	}
}

// TestPlanGate_firstCallSendsThePlanThenDeniesWithTheLinkOfItsVersion checks that on the first
// ExitPlanMode call the gate flushes the plan to Kaya, waits until Kaya shows it, then denies the
// call with the link of the plan version, tells the user the same link, and keeps the plan for the
// next call.
func TestPlanGate_firstCallSendsThePlanThenDeniesWithTheLinkOfItsVersion(t *testing.T) {
	kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewOpen)}}
	var checks int
	// The record hook has not queued the plan, then has, then the flush sent it.
	repo, state, flushes := gateEnv(t, kaya, func() (bool, bool) { checks++; return checks > 1, checks > 2 })

	out, _ := runGate(t, repo, "PreToolUse", nil)

	answer := decode(t, out)
	if answer.Output == nil || answer.Output.Decision != "deny" || answer.Output.Event != "PreToolUse" {
		t.Fatalf("answer = %s, want a PreToolUse deny", out)
	}
	link := "Plan v2 is in Kaya for review: " + gatePlanURL
	if !strings.HasPrefix(answer.Output.Reason, link) || !strings.Contains(answer.Output.Reason, "call ExitPlanMode again right away") {
		t.Fatalf("reason = %q, want the link and the call to retry", answer.Output.Reason)
	}
	if answer.SystemMessage != link {
		t.Fatalf("systemMessage = %q, want %q", answer.SystemMessage, link)
	}
	if len(*flushes) != 1 || (*flushes)[0].sessionID != gateSession {
		t.Fatalf("flushes = %+v, want one of the session before the plan was in Kaya", *flushes)
	}
	if got := gateState(t, state)[planHash(gatePlan)]; got != (gatedPlan{PlanID: gatePlanID, PlanURL: gatePlanURL, Version: 2}) {
		t.Fatalf("state = %+v, want plan v2 kept for the next call", got)
	}
}

// TestPlanGate_aPlanNotInKayaInTimeFailsOpenWithoutAnOlderLink checks that when the plan is queued
// but never delivered to Kaya within the time bound, the gate allows the call with a notice that
// the plan did not show in Kaya, and asks Kaya for no plans and no feedback, so no older link is shown.
func TestPlanGate_aPlanNotInKayaInTimeFailsOpenWithoutAnOlderLink(t *testing.T) {
	kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(1, client.ReviewOpen)}}
	repo, state, _ := gateEnv(t, kaya, func() (bool, bool) { return true, false })
	planShowBound = 100 * time.Millisecond

	out, _ := runGate(t, repo, "PreToolUse", nil)

	assertFailedOpen(t, out, state, "the plan did not show in Kaya within")
	if calls := kaya.seen(); len(calls) != 0 {
		t.Fatalf("Kaya got %v, want no plan read before the plan was sent", calls)
	}
}

// TestPlanGate_failsOpenWhenKayaCannotBeAsked checks that the gate allows the call with a notice
// and a log line when Kaya cannot be asked: a refused token, Kaya offline, no session plan in Kaya,
// or a flush that fails.
func TestPlanGate_failsOpenWhenKayaCannotBeAsked(t *testing.T) {
	for name, tc := range map[string]struct {
		prepare func(t *testing.T, kaya *gateKaya)
		unsent  bool
		reason  string
	}{
		"a refused token": {
			prepare: func(t *testing.T, kaya *gateKaya) { kaya.status = []int{http.StatusUnauthorized} },
			reason:  "read the session's plans in Kaya: Kaya API answered 401",
		},
		"Kaya offline": {
			prepare: func(t *testing.T, kaya *gateKaya) { t.Setenv(config.EnvAPIURL, "http://127.0.0.1:1") },
			reason:  "read the session's plans in Kaya",
		},
		"no session plan": {
			prepare: func(t *testing.T, kaya *gateKaya) {
				kaya.plans = []client.SessionPlan{{PlanID: "x", Kind: "SPEC", PlanURL: "u", LatestVersionNumber: 1, ReviewState: "OPEN"}}
			},
			reason: "the plan did not show in Kaya within",
		},
		"a failed flush": {
			prepare: func(t *testing.T, kaya *gateKaya) { fakeFlush(t, os.ErrDeadlineExceeded) },
			unsent:  true,
			reason:  "the plan did not reach Kaya",
		},
	} {
		t.Run(name, func(t *testing.T) {
			kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewOpen)}}
			repo, state, _ := gateEnv(t, kaya, func() (bool, bool) { return true, !tc.unsent })
			planShowBound = 100 * time.Millisecond
			tc.prepare(t, kaya)

			out, _ := runGate(t, repo, "PreToolUse", nil)

			assertFailedOpen(t, out, state, tc.reason)
		})
	}
}

// TestPlanGate_failsOpenWithoutAPlanOrOutsideTheRepositoryList checks that the gate allows the call
// with a notice when the call carries no plan, the plan is longer than Kaya records, the session id
// is not valid, or the checkout is not on Kaya's repository list, and asks Kaya nothing in the last
// case.
func TestPlanGate_failsOpenWithoutAPlanOrOutsideTheRepositoryList(t *testing.T) {
	t.Run("no plan", func(t *testing.T) {
		kaya := &gateKaya{}
		repo, state, _ := gateEnv(t, kaya, sentPlan)
		out, _ := runGate(t, repo, "PreToolUse", map[string]any{"tool_input": map[string]any{"plan": " "}})
		assertFailedOpen(t, out, state, "carries no plan")
	})
	t.Run("a plan the recorder does not capture", func(t *testing.T) {
		kaya := &gateKaya{}
		repo, state, _ := gateEnv(t, kaya, sentPlan)
		long := strings.Repeat("x", capture.PlanContentLimit+1)
		out, _ := runGate(t, repo, "PreToolUse", map[string]any{"tool_input": map[string]any{"plan": long}})
		assertFailedOpen(t, out, state, "more than Kaya records")
	})
	t.Run("no session id", func(t *testing.T) {
		kaya := &gateKaya{}
		repo, state, _ := gateEnv(t, kaya, sentPlan)
		out, _ := runGate(t, repo, "PreToolUse", map[string]any{"session_id": "../x"})
		assertFailedOpen(t, out, state, "no valid session id")
	})
	t.Run("not on the list", func(t *testing.T) {
		kaya := &gateKaya{}
		gateEnv(t, kaya, sentPlan)
		other, state := recordEnv(t, false)
		t.Setenv(machine.EnvToken, "kyt_ok")
		out, _ := runGate(t, other, "PreToolUse", nil)
		assertFailedOpen(t, out, state, "not on Kaya's repository list")
		if calls := kaya.seen(); len(calls) != 0 {
			t.Fatalf("Kaya got %v, want nothing", calls)
		}
	})
}

// TestPlanGate_nextCallAllowsAnApprovalWithTheInputUnchangedAndTheReviewersText checks that after a
// reviewer approved the shown version, the next call is allowed with the tool input unchanged and
// the reviewers' text of that version as context, without feedback on other versions, the feedback
// is acknowledged, and the plan is marked approved so the terminal approval is not posted again.
func TestPlanGate_nextCallAllowsAnApprovalWithTheInputUnchangedAndTheReviewersText(t *testing.T) {
	kaya := &gateKaya{
		plans: []client.SessionPlan{sessionPlan(2, client.ReviewApproved)},
		feedback: []client.PlanFeedback{
			gateFeedback("f-old", client.DecisionRequestChanges, "Old version.", 1),
			gateFeedback("f-1", client.DecisionComment, "Mind the timeout.", 2),
			gateFeedback("f-2", client.DecisionApprove, "Go.", 2),
		},
	}
	repo, state, flushes := gateEnv(t, kaya, sentPlan)
	seedGate(t, state, false)

	out, _ := runGate(t, repo, "PreToolUse", nil)

	answer := decode(t, out)
	if answer.Output == nil || answer.Output.Decision != "allow" {
		t.Fatalf("answer = %s, want allow", out)
	}
	if !reflect.DeepEqual(answer.Output.UpdatedInput, gateInput()) {
		t.Fatalf("updatedInput = %v, want the call's input %v", answer.Output.UpdatedInput, gateInput())
	}
	for _, want := range []string{"plan v2", "approved", "Mind the timeout.", "Go."} {
		if !strings.Contains(answer.Output.AdditionalContext, want) {
			t.Fatalf("additionalContext = %q, want %q", answer.Output.AdditionalContext, want)
		}
	}
	if strings.Contains(answer.Output.AdditionalContext, "Old version.") {
		t.Fatalf("additionalContext = %q holds feedback on another version", answer.Output.AdditionalContext)
	}
	if !strings.Contains(answer.SystemMessage, gatePlanURL) {
		t.Fatalf("systemMessage = %q, want the link", answer.SystemMessage)
	}
	if len(kaya.acks) != 1 || !reflect.DeepEqual(kaya.acks[0]["feedbackIds"], []any{"f-1", "f-2"}) {
		t.Fatalf("acks = %v, want f-1 and f-2", kaya.acks)
	}
	if !gateState(t, state)[planHash(gatePlan)].Approved {
		t.Fatal("state not approved: the terminal approval would be posted after an approval in Kaya")
	}
	if len(*flushes) != 0 {
		t.Fatalf("flushes = %+v, want none while waiting", *flushes)
	}
}

// TestPlanGate_nextCallTakesTheReviewStateWithoutFeedback checks that an approved plan without any
// feedback still allows the next call with the tool input.
func TestPlanGate_nextCallTakesTheReviewStateWithoutFeedback(t *testing.T) {
	kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewApproved)}}
	repo, state, _ := gateEnv(t, kaya, sentPlan)
	seedGate(t, state, false)

	answer := decode(t, mustOut(runGate(t, repo, "PreToolUse", nil)))

	if answer.Output == nil || answer.Output.Decision != "allow" || answer.Output.UpdatedInput == nil {
		t.Fatalf("answer = %+v, want allow with the input", answer)
	}
}

func mustOut(stdout, _ string) string { return stdout }

// TestPlanGate_nextCallDeniesWithTheReviewersText checks that the next call is denied with the
// reviewers' text and the instruction to revise and call ExitPlanMode again, and each feedback is
// acknowledged, for requested changes, for a comment only, and for requested changes without text,
// which gets a default sentence.
func TestPlanGate_nextCallDeniesWithTheReviewersText(t *testing.T) {
	for name, tc := range map[string]struct {
		feedback []client.PlanFeedback
		state    string
		want     string
	}{
		"changes requested": {
			feedback: []client.PlanFeedback{gateFeedback("f-1", client.DecisionRequestChanges, "Split step 1.", 2)},
			state:    client.ReviewChangesRequested, want: "Split step 1.",
		},
		"a comment only": {
			feedback: []client.PlanFeedback{gateFeedback("f-1", client.DecisionComment, "Why 15 minutes?", 2)},
			state:    client.ReviewOpen, want: "Why 15 minutes?",
		},
		"changes requested without text": {
			state: client.ReviewChangesRequested, want: "A reviewer asked for changes.",
		},
	} {
		t.Run(name, func(t *testing.T) {
			kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(2, tc.state)}, feedback: tc.feedback}
			repo, state, _ := gateEnv(t, kaya, sentPlan)
			seedGate(t, state, false)

			answer := decode(t, mustOut(runGate(t, repo, "PreToolUse", nil)))

			if answer.Output == nil || answer.Output.Decision != "deny" {
				t.Fatalf("answer = %+v, want deny", answer)
			}
			for _, want := range []string{tc.want, "Revise the plan to address this feedback, then call ExitPlanMode again."} {
				if !strings.Contains(answer.Output.Reason, want) {
					t.Fatalf("reason = %q, want %q", answer.Output.Reason, want)
				}
			}
			if len(kaya.acks) != len(tc.feedback) {
				t.Fatalf("acks = %v, want one per feedback call", kaya.acks)
			}
		})
	}
}

// TestPlanGate_aWindowWithoutVerdictAsksWithTheLink checks that when the waiting window ends with
// no verdict, while Kaya answers 503 once and polling goes on, the gate asks the user in the
// terminal and names the link.
func TestPlanGate_aWindowWithoutVerdictAsksWithTheLink(t *testing.T) {
	kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewOpen)}, status: []int{http.StatusServiceUnavailable}}
	repo, state, _ := gateEnv(t, kaya, sentPlan)
	seedGate(t, state, false)
	planGateWindow = 150 * time.Millisecond

	answer := decode(t, mustOut(runGate(t, repo, "PreToolUse", nil)))

	if answer.Output == nil || answer.Output.Decision != "ask" || !strings.Contains(answer.Output.Reason, gatePlanURL) {
		t.Fatalf("answer = %+v, want ask with the link", answer)
	}
	if !strings.Contains(answer.SystemMessage, gatePlanURL) {
		t.Fatalf("systemMessage = %q, want the link", answer.SystemMessage)
	}
	if polls := len(kaya.seen()); polls < 3 {
		t.Fatalf("Kaya got %d calls, want polling to go on after a 503", polls)
	}
}

// TestPlanGate_aTransientErrorIsTriedAgain checks that a transient 502 from Kaya while waiting is
// retried, and the approval that follows allows the call.
func TestPlanGate_aTransientErrorIsTriedAgain(t *testing.T) {
	kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewApproved)}, status: []int{http.StatusBadGateway}}
	repo, state, _ := gateEnv(t, kaya, sentPlan)
	seedGate(t, state, false)

	answer := decode(t, mustOut(runGate(t, repo, "PreToolUse", nil)))

	if answer.Output == nil || answer.Output.Decision != "allow" {
		t.Fatalf("answer = %+v, want allow after the retry", answer)
	}
}

// TestPlanGate_waitingFailsOpenWhenTheVersionCanGetNoVerdict checks that while waiting, the gate
// allows the call with a notice that names the cause when the version can get no verdict: a refused
// token, a newer version in Kaya, or a closed plan.
func TestPlanGate_waitingFailsOpenWhenTheVersionCanGetNoVerdict(t *testing.T) {
	for name, tc := range map[string]struct {
		kaya   *gateKaya
		reason string
	}{
		"a refused token": {
			kaya:   &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewOpen)}, status: []int{http.StatusUnauthorized}},
			reason: "read the plan feedback in Kaya",
		},
		"a newer version": {
			kaya:   &gateKaya{plans: []client.SessionPlan{sessionPlan(3, client.ReviewOpen)}},
			reason: "Kaya holds plan v3 now, not v2",
		},
		"a closed plan": {
			kaya:   &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewClosed)}},
			reason: "plan v2 was closed in Kaya",
		},
	} {
		t.Run(name, func(t *testing.T) {
			repo, state, _ := gateEnv(t, tc.kaya, sentPlan)
			seedGate(t, state, false)
			out, _ := runGate(t, repo, "PreToolUse", nil)
			assertFailedOpen(t, out, state, tc.reason)
		})
	}
}

// TestPlanGate_aCloudRunIsNeverGated checks that a cloud run is never gated: for each cloud mode,
// both the PreToolUse and the PostToolUse hook print nothing and do not ask Kaya or flush.
func TestPlanGate_aCloudRunIsNeverGated(t *testing.T) {
	for mode, setCloud := range cloudModes {
		for _, event := range []string{"PreToolUse", "PostToolUse"} {
			t.Run(mode+" "+event, func(t *testing.T) {
				kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewOpen)}}
				repo, _, flushes := gateEnv(t, kaya, sentPlan)
				setCloud(t)

				out, errOut := runGate(t, repo, event, map[string]any{"tool_response": map[string]any{"plan": gatePlan}})

				if out != "" || errOut != "" {
					t.Fatalf("stdout %q, stderr %q, want nothing in a cloud run", out, errOut)
				}
				if calls := kaya.seen(); len(calls) != 0 || len(*flushes) != 0 {
					t.Fatalf("Kaya got %v and %d flushes, want none", calls, len(*flushes))
				}
			})
		}
	}
}

// TestPlanGate_afterExitPlanModeRecordsTheTerminalApproval checks that after ExitPlanMode succeeded
// in the terminal, the PostToolUse hook posts the approval of the shown plan version to Kaya and
// marks it, also for a plan the gate never showed, and does nothing when Kaya already approved the
// plan, the call failed, or there is no tool response.
func TestPlanGate_afterExitPlanModeRecordsTheTerminalApproval(t *testing.T) {
	response := map[string]any{"plan": gatePlan, "isAgent": false, "filePath": "/tmp/plans/plan.md"}
	t.Run("of a shown plan", func(t *testing.T) {
		kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewOpen)}}
		repo, state, _ := gateEnv(t, kaya, sentPlan)
		seedGate(t, state, false)

		out, errOut := runGate(t, repo, "PostToolUse", map[string]any{"tool_response": response})

		if out != "" || errOut != "" {
			t.Fatalf("stdout %q, stderr %q, want nothing", out, errOut)
		}
		want := []map[string]any{{"sessionId": gateSession, "versionNumber": float64(2)}}
		if !reflect.DeepEqual(kaya.approvals, want) {
			t.Fatalf("approvals = %v, want %v", kaya.approvals, want)
		}
		if !gateState(t, state)[planHash(gatePlan)].Approved {
			t.Fatal("state not approved after the terminal approval")
		}
	})
	t.Run("of a plan the gate never showed", func(t *testing.T) {
		kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewOpen)}}
		repo, _, _ := gateEnv(t, kaya, sentPlan)

		runGate(t, repo, "PostToolUse", map[string]any{"tool_response": response})

		if len(kaya.approvals) != 1 {
			t.Fatalf("approvals = %v, want one after finding the plan", kaya.approvals)
		}
	})
	for name, tc := range map[string]struct {
		approved bool
		response any
	}{
		"approved in Kaya": {approved: true, response: response},
		"a failed call":    {response: "Error: the plan file is missing"},
		"no tool response": {response: nil},
	} {
		t.Run("not after "+name, func(t *testing.T) {
			kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewOpen)}}
			repo, state, _ := gateEnv(t, kaya, sentPlan)
			seedGate(t, state, tc.approved)

			out, errOut := runGate(t, repo, "PostToolUse", map[string]any{"tool_response": tc.response})

			if out != "" || errOut != "" || len(kaya.seen()) != 0 {
				t.Fatalf("stdout %q, stderr %q, calls %v; want nothing", out, errOut, kaya.seen())
			}
		})
	}
}

// TestPlanGate_aRefusedTerminalApprovalIsLoggedAndToldAndBlocksNothing checks that when Kaya
// refuses the terminal approval with a conflict, the hook blocks nothing, prints only a
// systemMessage that tells the user Kaya did not record the approval, logs the refusal with its
// error code, and leaves the plan unapproved.
func TestPlanGate_aRefusedTerminalApprovalIsLoggedAndToldAndBlocksNothing(t *testing.T) {
	kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewChangesRequested)}, approveSay: http.StatusConflict}
	repo, state, _ := gateEnv(t, kaya, sentPlan)
	seedGate(t, state, false)

	out, errOut := runGate(t, repo, "PostToolUse", map[string]any{"tool_response": map[string]any{"plan": gatePlan}})

	var fields map[string]any
	if err := json.Unmarshal([]byte(out), &fields); err != nil || len(fields) != 1 || errOut != "" {
		t.Fatalf("stdout %q, stderr %q, want a systemMessage and nothing else", out, errOut)
	}
	message := decode(t, out).SystemMessage
	for _, want := range []string{"Kaya did not record the approval you gave in the terminal", "stays unapproved in Kaya", gatePlanURL} {
		if !strings.Contains(message, want) {
			t.Fatalf("systemMessage = %q, want %q", message, want)
		}
	}
	log := recorderLog(t, state)
	if !strings.Contains(log, "the approval in the terminal did not reach Kaya") || !strings.Contains(log, "KAY_PLN_007") {
		t.Fatalf("recorder log = %q, want the refused approval", log)
	}
	if gateState(t, state)[planHash(gatePlan)].Approved {
		t.Fatal("state approved although Kaya refused")
	}
}

// TestPlanGate_aTerminalApprovalKayaRecordedIsNotToldAsMissedWhenItsMarkIsNotSaved checks that when
// Kaya recorded the terminal approval but the gate cannot save its own approved mark, the user is
// not told the approval was missed, and the unsaved mark is logged.
func TestPlanGate_aTerminalApprovalKayaRecordedIsNotToldAsMissedWhenItsMarkIsNotSaved(t *testing.T) {
	kaya := &gateKaya{plans: []client.SessionPlan{sessionPlan(2, client.ReviewOpen)}}
	repo, state, _ := gateEnv(t, kaya, sentPlan)
	seedGate(t, state, false)
	if err := os.Chmod(filepath.Join(capture.SessionDir(state, gateSession), planGateFile), 0o400); err != nil {
		t.Fatal(err)
	}

	out, errOut := runGate(t, repo, "PostToolUse", map[string]any{"tool_response": map[string]any{"plan": gatePlan}})

	if out != "" || errOut != "" {
		t.Fatalf("stdout %q, stderr %q, want nothing after Kaya recorded the approval", out, errOut)
	}
	if len(kaya.approvals) != 1 {
		t.Fatalf("approvals = %v, want one", kaya.approvals)
	}
	if log := recorderLog(t, state); !strings.Contains(log, planGateFile) {
		t.Fatalf("recorder log = %q, want the unsaved mark", log)
	}
}

// TestPlanGate_anAcknowledgementThatDoesNotReachKaya checks that when the acknowledgement of the
// feedback is refused after the verdict was read, the gate still allows the call: in a checkout
// Kaya delivers to, the ids wait in the acks file for oba kaya watch, and in a checkout not cut
// over the failure is logged and no acks file is written.
func TestPlanGate_anAcknowledgementThatDoesNotReachKaya(t *testing.T) {
	setup := func(t *testing.T) (kaya *gateKaya, repo, state string) {
		t.Helper()
		kaya = &gateKaya{
			plans:    []client.SessionPlan{sessionPlan(2, client.ReviewApproved)},
			feedback: []client.PlanFeedback{gateFeedback("f-1", client.DecisionApprove, "Go.", 2)},
			// The verdict is read; the acknowledgement after the answer is refused.
			status: []int{http.StatusOK, http.StatusServiceUnavailable},
		}
		repo, state, _ = gateEnv(t, kaya, sentPlan)
		seedGate(t, state, false)
		return kaya, repo, state
	}
	acksFile := func(repo string) string { return filepath.Join(repo, ".kaya", "inbox", gateSession+".acks.json") }
	t.Run("waits for the watcher in a checkout Kaya delivers to", func(t *testing.T) {
		kaya, repo, _ := setup(t)

		out, errOut := runGate(t, repo, "PreToolUse", nil)

		if answer := decode(t, out); answer.Output == nil || answer.Output.Decision != "allow" || errOut != "" {
			t.Fatalf("answer = %s, stderr %q; want allow", out, errOut)
		}
		if len(kaya.acks) != 0 {
			t.Fatalf("acks = %v, want the refused one only", kaya.acks)
		}
		data, err := os.ReadFile(acksFile(repo))
		if err != nil || !strings.Contains(string(data), `"f-1"`) {
			t.Fatalf("acks file = %s, %v; want f-1 queued for oba kaya watch", data, err)
		}
	})
	t.Run("is logged in a checkout not cut over, which gets no acks file", func(t *testing.T) {
		_, repo, state := setup(t)
		skillstest.NotCutOver(t, repo)

		out, errOut := runGate(t, repo, "PreToolUse", nil)

		if answer := decode(t, out); answer.Output == nil || answer.Output.Decision != "allow" || errOut != "" {
			t.Fatalf("answer = %s, stderr %q; want allow", out, errOut)
		}
		if log := recorderLog(t, state); !strings.Contains(log, "not acknowledged in Kaya") {
			t.Fatalf("recorder log = %q, want the failed acknowledgement", log)
		}
		if _, err := os.Stat(acksFile(repo)); !os.IsNotExist(err) {
			t.Fatalf("acks file written in a checkout not cut over: %v", err)
		}
	})
}
