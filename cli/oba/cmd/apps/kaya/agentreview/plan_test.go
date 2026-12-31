package agentreview

import (
	"encoding/json"
	"net/http"
	"strings"
	"testing"
)

const (
	planID          = "11111111-2222-3333-4444-555555555555"
	versionID       = "66666666-7777-8888-9999-aaaaaaaaaaaa"
	planShowRoute   = "GET /kaya/delivery/agent-plan-reviews/" + planID + "/versions/" + versionID
	planDecideRoute = "POST /kaya/delivery/agent-plan-reviews"
	decidedJSON     = `{"success":true,"data":{"planId":"` + planID + `","versionId":"` + versionID +
		`","decision":"REQUEST_CHANGES","feedbackId":"fb-1"}}`
)

// TestPlanShowPrintsTheVersionAsIndentedJSON checks that show reads the version with the machine
// token and no organization header, prints Kaya's data indented, and keeps it for --json.
func TestPlanShowPrintsTheVersionAsIndentedJSON(t *testing.T) {
	api := newAPI(t)
	api.Respond(planShowRoute, http.StatusOK, `{"success":true,"data":{"planId":"`+planID+`","latest":true,"content":"1. Do it"}}`)
	flush := captureJSON(t)

	out, _, err := runAgentReview(t, "", "plan", "show", "--plan", planID, "--version", versionID)
	if err != nil {
		t.Fatal(err)
	}
	if want := "{\n  \"planId\": \"" + planID + "\",\n  \"latest\": true,\n  \"content\": \"1. Do it\"\n}\n"; out != want {
		t.Errorf("output = %q, want %q", out, want)
	}
	req := api.Request(planShowRoute)
	if req.Auth != "Bearer "+machineToken || req.Org != "" {
		t.Errorf("sent Authorization %q and organization %q", req.Auth, req.Org)
	}
	var got map[string]any
	if err := json.Unmarshal([]byte(flush()), &got); err != nil || got["content"] != "1. Do it" {
		t.Errorf("--json = %v (%v)", got, err)
	}
}

// TestPlanShowRefusesBadIDsBeforeAnyCall checks that an id that is not a UUID is refused before
// Kaya is called.
func TestPlanShowRefusesBadIDsBeforeAnyCall(t *testing.T) {
	cases := map[string]struct{ plan, version, want string }{
		"plan":    {"plan-1", versionID, "--plan must be"},
		"version": {planID, "", "--version must be"},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			api := newAPI(t)
			_, _, err := runAgentReview(t, "", "plan", "show", "--plan", tc.plan, "--version", tc.version)
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Fatalf("got %v, want %q", err, tc.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

// TestPlanDecideSendsTheDecisionAndPrintsIt checks that decide sends the flags and the body file as
// the contract's JSON and prints the recorded decision.
func TestPlanDecideSendsTheDecisionAndPrintsIt(t *testing.T) {
	api := newAPI(t)
	api.Respond(planDecideRoute, http.StatusCreated, decidedJSON)
	body := writeFile(t, "comment.md", "Split step 3.\n")

	out, _, err := runAgentReview(t, "", "plan", "decide", "--plan", planID, "--version", versionID,
		"--event", "REQUEST_CHANGES", "--body-file", body)
	if err != nil {
		t.Fatal(err)
	}
	if want := "Plan " + planID + " version " + versionID + ": REQUEST_CHANGES (feedback fb-1)\n"; out != want {
		t.Errorf("output = %q, want %q", out, want)
	}
	req := api.Request(planDecideRoute)
	want := `{"planId":"` + planID + `","versionId":"` + versionID + `","decision":"REQUEST_CHANGES","comment":"Split step 3.\n"}`
	if req.Body != want {
		t.Errorf("body = %s\nwant   %s", req.Body, want)
	}
	if req.Auth != "Bearer "+machineToken || req.Org != "" {
		t.Errorf("sent Authorization %q and organization %q", req.Auth, req.Org)
	}
}

// TestPlanDecideApprovesWithoutAComment checks that an approval with no body file, or with a
// blank one, sends an empty comment.
func TestPlanDecideApprovesWithoutAComment(t *testing.T) {
	for name, args := range map[string][]string{
		"no file":    nil,
		"blank file": {"--body-file", "-"},
	} {
		t.Run(name, func(t *testing.T) {
			api := newAPI(t)
			api.Respond(planDecideRoute, http.StatusCreated, decidedJSON)

			if _, _, err := runAgentReview(t, " \n", append([]string{"plan", "decide", "--plan", planID,
				"--version", versionID, "--event", "APPROVE"}, args...)...); err != nil {
				t.Fatal(err)
			}
			if body := api.Request(planDecideRoute).Body; !strings.HasSuffix(body, `"decision":"APPROVE","comment":""}`) {
				t.Errorf("body = %s", body)
			}
		})
	}
}

// TestPlanDecideStopsWhenThePlanMovedOn checks that a 409 with a plan code, a newer version or a
// plan decided already, exits 4 with Kaya's code on stderr, and that the decision is sent once.
func TestPlanDecideStopsWhenThePlanMovedOn(t *testing.T) {
	api := newAPI(t)
	api.Respond(planDecideRoute, http.StatusConflict, `{"success":false,"error":{"code":"KAY_PLN_005",`+
		`"message":"This agent plan is already approved or sent back."}}`)

	_, errOut, err := runAgentReview(t, "", "plan", "decide", "--plan", planID, "--version", versionID, "--event", "APPROVE")
	if code := exitCode(err); code != exitReviewStale {
		t.Fatalf("exit %d (%v), want %d", code, err, exitReviewStale)
	}
	if want := "Error: KAY_PLN_005: This agent plan is already approved or sent back.\n"; errOut != want {
		t.Errorf("stderr = %q, want %q", errOut, want)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v, want one post", calls)
	}
}

// TestPlanDecideTreatsARefusedCallerAsRefused checks that a 403, a caller that is not the reviewer
// agent, exits 3 like any refusal and not 4.
func TestPlanDecideTreatsARefusedCallerAsRefused(t *testing.T) {
	api := newAPI(t)
	api.Respond(planDecideRoute, http.StatusForbidden, `{"success":false,"error":{"code":"KAY_AGW_045",`+
		`"message":"Only the reviewer agent may review plans, pull requests, config changes and proposed actions."}}`)

	_, _, err := runAgentReview(t, "", "plan", "decide", "--plan", planID, "--version", versionID, "--event", "APPROVE")
	if code := exitCode(err); code != 3 {
		t.Fatalf("exit %d (%v), want 3", code, err)
	}
}

// TestPlanDecideRefusesBadFlagsBeforeAnyCall checks that a wrong id or event, COMMENT included
// since it gives no verdict, and a request for changes without words are refused before Kaya is
// called.
func TestPlanDecideRefusesBadFlagsBeforeAnyCall(t *testing.T) {
	cases := map[string]struct {
		plan, version, event, stdin string
		args                        []string
		want                        string
	}{
		"plan":            {"plan-1", versionID, "APPROVE", "", nil, "--plan must be"},
		"version":         {planID, "v1", "APPROVE", "", nil, "--version must be"},
		"event":           {planID, versionID, "approve", "", nil, "--event must be one of APPROVE, REQUEST_CHANGES"},
		"comment":         {planID, versionID, "COMMENT", "", nil, "--event must be one of APPROVE, REQUEST_CHANGES"},
		"no body file":    {planID, versionID, "REQUEST_CHANGES", "", nil, "--body-file is required for REQUEST_CHANGES"},
		"blank body file": {planID, versionID, "REQUEST_CHANGES", " \n", []string{"--body-file", "-"}, "--body-file: stdin is empty"},
		"long comment":    {planID, versionID, "APPROVE", strings.Repeat("a", 4001), []string{"--body-file", "-"}, "the API takes at most 4000"},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			api := newAPI(t)
			_, _, err := runAgentReview(t, tc.stdin, append([]string{"plan", "decide", "--plan", tc.plan,
				"--version", tc.version, "--event", tc.event}, tc.args...)...)
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Fatalf("got %v, want %q", err, tc.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}
