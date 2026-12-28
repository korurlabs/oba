package fact

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const proposeRoute = "POST /otak/facts"

func TestProposeSendsTheObjectUnchanged(t *testing.T) {
	api := newAPI(t)
	api.Respond(proposeRoute, http.StatusCreated, `{"data":`+versionJSON("PROPOSED")+`}`)
	flush := captureJSON(t)

	out, _, err := run(t, proposalJSON, "propose")
	if err != nil {
		t.Fatal(err)
	}
	want := "Proposed fact SAMPLE-KEY-A version 2\n" + block("PROPOSED") +
		"It holds only after a person approves it: oba otak fact approve " + idVersion + "\n"
	if out != want {
		t.Errorf("stdout =\n%s\nwant\n%s", out, want)
	}
	if got := api.Request(proposeRoute).Body; got != proposalJSON {
		t.Errorf("body = %s", got)
	}
	if got := flush(); !strings.HasPrefix(got, "{\n  \"id\": \""+idVersion+`"`) {
		t.Errorf("json =\n%s", got)
	}
}

func TestProposeUnknownKeyIsNotSent(t *testing.T) {
	api := newAPI(t)
	out, errOut, err := run(t, `{"key":"SAMPLE-KEY-A","sourc":"Sample source"}`, "propose")
	checkFailure(t, out, errOut, err, 1, `unknown field "sourc". Did you mean "source"?`)
	checkCalls(t, api)
}

func TestProposeWithoutAnObjectMakesNoCall(t *testing.T) {
	for _, tt := range []struct {
		name, stdin, want string
		terminal          bool
	}{
		{"terminal", proposalJSON, "no JSON on stdin; pass one JSON object, as 'oba otak fact propose --help' shows", true},
		{"empty", "", "no JSON on stdin", false},
		{"array", "[" + proposalJSON + "]", "not an array", false},
		{"invalid JSON", `{"key":`, "stdin is not valid JSON", false},
	} {
		t.Run(tt.name, func(t *testing.T) {
			api := newAPI(t)
			t.Setenv("OBA_API_URL", api.URL())
			t.Setenv("OBA_TOKEN", "oat_sample")
			clitest.FakeTerminal(t, &stdinIsTerminal, tt.terminal)
			out, errOut, err := run(t, tt.stdin, "propose")
			checkFailure(t, out, errOut, err, 1, tt.want)
			checkNoRequest(t, api)
		})
	}
}

func TestProposeRefusedByTheAPI(t *testing.T) {
	for _, tt := range []struct {
		name, body, want string
		status           int
	}{
		{"open proposal", `{"error":{"code":"OTK_STA_016","message":"The fact has an open proposal.","errorValues":{"key":"has an open proposal"}}}`,
			"OTK_STA_016: The fact has an open proposal.\n  key: has an open proposal", http.StatusConflict},
		{"invalid value", `{"error":{"code":"GEN_VAL_001","message":"Validation failed.","errorValues":{"endDate":"is in the past"}}}`,
			"GEN_VAL_001: Validation failed.\n  endDate: is in the past", http.StatusUnprocessableEntity},
	} {
		t.Run(tt.name, func(t *testing.T) {
			api := newAPI(t)
			api.Respond(proposeRoute, tt.status, tt.body)
			out, errOut, err := run(t, proposalJSON, "propose")
			checkFailure(t, out, errOut, err, 1, tt.want)
		})
	}
}

func TestProposeHelpListsTheFields(t *testing.T) {
	api := newAPI(t)
	out, _, err := run(t, "", "propose", "--help")
	if err != nil || !strings.Contains(out, `"ownerUserId": string`) || !strings.Contains(out, `"PUBLIC" | "INTERNAL"`) || !strings.Contains(out, "(required)") {
		t.Errorf("err = %v, stdout =\n%s", err, out)
	}
	checkCalls(t, api)

	api.Respond("GET /v3/api-docs", http.StatusBadGateway, "")
	out, _, err = run(t, "", "propose", "--help")
	if err != nil || !strings.Contains(out, "Fields unavailable: Could not read the field list") || !strings.Contains(out, "Usage:") {
		t.Errorf("without the API: err = %v, stdout =\n%s", err, out)
	}
}

func TestProposeHelpWithoutASignIn(t *testing.T) {
	clitest.SetupHome(t)
	out, _, err := run(t, "", "propose", "--help")
	if err != nil || !strings.Contains(out, "Fields unavailable: You are not logged in.") {
		t.Errorf("err = %v, stdout =\n%s", err, out)
	}
}

// The lines around the block name the key and the id, so controls are removed from them too.
func TestProposeRemovesControlsAroundTheBlock(t *testing.T) {
	api := newAPI(t)
	api.Respond(proposeRoute, http.StatusCreated, `{"data":{"id":"v\u001b[31m1\nx","key":"A\u202e\u001b[2J\nB","versionNumber":1,"text":"Sample text"}}`)
	out, _, err := run(t, proposalJSON, "propose")
	if err != nil || !strings.HasPrefix(out, "Proposed fact A B version 1\n") || !strings.HasSuffix(out, "oba otak fact approve v1 x\n") {
		t.Errorf("err = %v, stdout = %q", err, out)
	}
}
