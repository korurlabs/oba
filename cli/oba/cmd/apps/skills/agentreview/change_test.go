package agentreview

import (
	"encoding/json"
	"net/http"
	"strings"
	"testing"
)

const (
	changeVersionID   = "bbbbbbbb-cccc-dddd-eeee-ffffffffffff"
	changeSubmittedAt = "2026-12-21T09:15:00.123456Z"
	changeShowRoute   = "GET /skills/delivery/agent-change-reviews/" + changeVersionID
	changeDecideRoute = "POST /skills/delivery/agent-change-reviews"
	changeDecidedJSON = `{"success":true,"data":{"versionId":"` + changeVersionID +
		`","decision":"REJECT","status":"DRAFT","reviewId":"rv-1"}}`
	notInReviewJSON = `{"success":false,"error":{"code":"KAY_CFG_017",` +
		`"message":"The version is not in review; only a version in review is reviewed."}}`
)

// TestChangeShowPrintsTheVersionAsIndentedJSON checks that show reads the version with the machine
// token and no organization header, prints Skills' data indented, and keeps it for --json.
func TestChangeShowPrintsTheVersionAsIndentedJSON(t *testing.T) {
	api := newAPI(t)
	api.Respond(changeShowRoute, http.StatusOK, `{"success":true,"data":{"versionId":"`+changeVersionID+
		`","number":7,"executableChange":false}}`)
	flush := captureJSON(t)

	out, _, err := runAgentReview(t, "", "change", "show", "--version", changeVersionID)
	if err != nil {
		t.Fatal(err)
	}
	if want := "{\n  \"versionId\": \"" + changeVersionID + "\",\n  \"number\": 7,\n  \"executableChange\": false\n}\n"; out != want {
		t.Errorf("output = %q, want %q", out, want)
	}
	req := api.Request(changeShowRoute)
	if req.Auth != "Bearer "+machineToken || req.Org != "" {
		t.Errorf("sent Authorization %q and organization %q", req.Auth, req.Org)
	}
	var got map[string]any
	if err := json.Unmarshal([]byte(flush()), &got); err != nil || got["number"] != float64(7) {
		t.Errorf("--json = %v (%v)", got, err)
	}
}

// TestChangeShowRefusesABadIDBeforeAnyCall checks that a version id that is not a UUID, or none, is
// refused before Skills is called.
func TestChangeShowRefusesABadIDBeforeAnyCall(t *testing.T) {
	for name, version := range map[string]string{"not a UUID": "v7", "missing": ""} {
		t.Run(name, func(t *testing.T) {
			api := newAPI(t)
			_, _, err := runAgentReview(t, "", "change", "show", "--version", version)
			if err == nil || !strings.Contains(err.Error(), "--version must be") {
				t.Fatalf("got %v, want the --version refusal", err)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

// TestChangeShowStopsWhenTheVersionLeftReview checks that a 409 with a config code, a version no
// longer in review, exits 4 with Skills' code on stderr, as a decide does.
func TestChangeShowStopsWhenTheVersionLeftReview(t *testing.T) {
	api := newAPI(t)
	api.Respond(changeShowRoute, http.StatusConflict, notInReviewJSON)

	_, errOut, err := runAgentReview(t, "", "change", "show", "--version", changeVersionID)
	if code := exitCode(err); code != exitReviewStale {
		t.Fatalf("exit %d (%v), want %d", code, err, exitReviewStale)
	}
	if want := "Error: KAY_CFG_017: The version is not in review; only a version in review is reviewed.\n"; errOut != want {
		t.Errorf("stderr = %q, want %q", errOut, want)
	}
}

// TestChangeDecideSendsTheDecisionAndPrintsIt checks that decide sends the flags and the body file
// as the contract's JSON, with the machine token and no organization header, prints the recorded
// decision and keeps Skills' answer for --json.
func TestChangeDecideSendsTheDecisionAndPrintsIt(t *testing.T) {
	api := newAPI(t)
	api.Respond(changeDecideRoute, http.StatusCreated, changeDecidedJSON)
	body := writeFile(t, "comment.md", "The new allow rule is too broad.\n")
	flush := captureJSON(t)

	out, _, err := runAgentReview(t, "", "change", "decide", "--version", changeVersionID,
		"--submitted-at", " "+changeSubmittedAt+" ", "--event", "REJECT", "--body-file", body)
	if err != nil {
		t.Fatal(err)
	}
	if want := "Pack version " + changeVersionID + ": REJECT, now DRAFT (review rv-1)\n"; out != want {
		t.Errorf("output = %q, want %q", out, want)
	}
	req := api.Request(changeDecideRoute)
	want := `{"versionId":"` + changeVersionID + `","submittedAt":"` + changeSubmittedAt +
		`","decision":"REJECT","comment":"The new allow rule is too broad.\n"}`
	if req.Body != want {
		t.Errorf("body = %s\nwant   %s", req.Body, want)
	}
	if req.Auth != "Bearer "+machineToken || req.Org != "" {
		t.Errorf("sent Authorization %q and organization %q", req.Auth, req.Org)
	}
	var got map[string]any
	if err := json.Unmarshal([]byte(flush()), &got); err != nil || got["reviewId"] != "rv-1" {
		t.Errorf("--json = %v (%v)", got, err)
	}
}

// TestChangeDecideApprovesWithoutAComment checks that an approval with no body file, or with a
// blank one, sends an empty comment.
func TestChangeDecideApprovesWithoutAComment(t *testing.T) {
	for name, args := range map[string][]string{
		"no file":    nil,
		"blank file": {"--body-file", "-"},
	} {
		t.Run(name, func(t *testing.T) {
			api := newAPI(t)
			api.Respond(changeDecideRoute, http.StatusCreated, changeDecidedJSON)

			if _, _, err := runAgentReview(t, " \n", append([]string{"change", "decide", "--version", changeVersionID,
				"--submitted-at", changeSubmittedAt, "--event", "APPROVE"}, args...)...); err != nil {
				t.Fatal(err)
			}
			if body := api.Request(changeDecideRoute).Body; !strings.HasSuffix(body, `"decision":"APPROVE","comment":""}`) {
				t.Errorf("body = %s", body)
			}
		})
	}
}

// TestChangeDecideStopsWhenTheVersionLeftReview checks that a 409 with a config code, a version no
// longer in review or a pack that moved on, exits 4 with Skills' code on stderr, and that the
// decision is sent once.
func TestChangeDecideStopsWhenTheVersionLeftReview(t *testing.T) {
	api := newAPI(t)
	api.Respond(changeDecideRoute, http.StatusConflict, notInReviewJSON)

	_, errOut, err := runAgentReview(t, "", "change", "decide", "--version", changeVersionID,
		"--submitted-at", changeSubmittedAt, "--event", "APPROVE")
	if code := exitCode(err); code != exitReviewStale {
		t.Fatalf("exit %d (%v), want %d", code, err, exitReviewStale)
	}
	if want := "Error: KAY_CFG_017: The version is not in review; only a version in review is reviewed.\n"; errOut != want {
		t.Errorf("stderr = %q, want %q", errOut, want)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v, want one post", calls)
	}
}

// TestChangeDecideTreatsOtherConflictsAsErrors checks that a 409 without a config code says nothing
// about the version, so it exits 1 like any other error and not 4.
func TestChangeDecideTreatsOtherConflictsAsErrors(t *testing.T) {
	api := newAPI(t)
	api.Respond(changeDecideRoute, http.StatusConflict, `{"success":false,"error":{"code":"KAY_PLN_005",`+
		`"message":"This agent plan is already approved or sent back."}}`)

	_, _, err := runAgentReview(t, "", "change", "decide", "--version", changeVersionID,
		"--submitted-at", changeSubmittedAt, "--event", "APPROVE")
	if code := exitCode(err); code != 1 {
		t.Fatalf("exit %d (%v), want 1", code, err)
	}
}

// TestChangeDecideTreatsARefusedCallerAsRefused checks that a 403, a caller that is not the
// reviewer agent or a change it may not decide, exits 3 like any refusal and not 4.
func TestChangeDecideTreatsARefusedCallerAsRefused(t *testing.T) {
	api := newAPI(t)
	api.Respond(changeDecideRoute, http.StatusForbidden, `{"success":false,"error":{"code":"KAY_CFG_004",`+
		`"message":"This user may not review this version."}}`)

	_, _, err := runAgentReview(t, "", "change", "decide", "--version", changeVersionID,
		"--submitted-at", changeSubmittedAt, "--event", "APPROVE")
	if code := exitCode(err); code != 3 {
		t.Fatalf("exit %d (%v), want 3", code, err)
	}
}

// TestChangeDecideRefusesBadFlagsBeforeAnyCall checks that a wrong id, a missing or malformed
// submit time, a wrong event, COMMENT and the plan's REQUEST_CHANGES included, a rejection without
// words and an oversize comment are refused before Skills is called.
func TestChangeDecideRefusesBadFlagsBeforeAnyCall(t *testing.T) {
	cases := map[string]struct {
		version, submittedAt, event, stdin string
		args                               []string
		want                               string
	}{
		"version":         {"v7", changeSubmittedAt, "APPROVE", "", nil, "--version must be"},
		"no version":      {"", changeSubmittedAt, "REJECT", "", nil, "--version must be"},
		"no submit time":  {changeVersionID, "", "APPROVE", "", nil, "--submitted-at must be"},
		"date only":       {changeVersionID, "2026-12-21", "APPROVE", "", nil, "--submitted-at must be"},
		"event":           {changeVersionID, changeSubmittedAt, "approve", "", nil, "--event must be one of APPROVE, REJECT"},
		"comment":         {changeVersionID, changeSubmittedAt, "COMMENT", "", nil, "--event must be one of APPROVE, REJECT"},
		"request changes": {changeVersionID, changeSubmittedAt, "REQUEST_CHANGES", "", nil, "--event must be one of APPROVE, REJECT"},
		"no body file":    {changeVersionID, changeSubmittedAt, "REJECT", "", nil, "--body-file must hold a comment for REJECT"},
		"blank body file": {changeVersionID, changeSubmittedAt, "REJECT", " \n", []string{"--body-file", "-"}, "--body-file must hold a comment for REJECT"},
		"long comment":    {changeVersionID, changeSubmittedAt, "APPROVE", strings.Repeat("a", 2001), []string{"--body-file", "-"}, "the API takes at most 2000"},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			api := newAPI(t)
			_, _, err := runAgentReview(t, tc.stdin, append([]string{"change", "decide", "--version", tc.version,
				"--submitted-at", tc.submittedAt, "--event", tc.event}, tc.args...)...)
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Fatalf("got %v, want %q", err, tc.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}
