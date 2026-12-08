package compliance

import (
	"bytes"
	"fmt"
	"net/http"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

// applicabilityRoute is the PUT that sets the applicability of requirement id.
func applicabilityRoute(id string) string {
	return "PUT " + requirementsURL + "/" + id + "/applicability"
}

// newApplicabilityAPI is newAPI that also serves the applicability request schema and the
// requirement list.
func newApplicabilityAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	api := newAPI(t)
	api.ServeDocs("testdata/api-docs-applicability.json")
	api.Respond("GET "+requirementsURL, http.StatusOK, requirementsJSON)
	return api
}

// withJustification is row with its applicability and justification replaced.
func withJustification(row string, applicable bool, justification string) string {
	return strings.Replace(row, `"applicable":true,"justification":null`,
		fmt.Sprintf(`"applicable":%t,"justification":%q`, applicable, justification), 1)
}

func TestApplicabilitySetSendsReasonForInclusion(t *testing.T) {
	api := newApplicabilityAPI(t)
	route := applicabilityRoute(idA813)
	api.Respond(route, http.StatusOK, `{"data":`+withJustification(a813JSON, true, "Customer data must survive")+`}`)
	stdin := `{"applicable": true, "justification": "Customer data must survive"}`
	out, _, err := runCLI(t, stdin, "kazan", "compliance", "requirement", "applicability", "set", "a.8.13")
	if err != nil || out != "Requirement A.8.13 Information backup: applicable yes (Reason for inclusion: Customer data must survive)\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request(route).Body; body != `{"applicable":true,"justification":"Customer data must survive"}` {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL, route}) {
		t.Errorf("calls = %v", calls)
	}
}

func TestApplicabilitySetInclusionWithoutJustification(t *testing.T) {
	api := newApplicabilityAPI(t)
	api.Respond("GET "+requirementsURL+isoQuery, http.StatusOK, requirementsJSON)
	route := applicabilityRoute(idA516)
	api.Respond(route, http.StatusOK, `{"data":`+a516JSON+`}`)
	out, _, err := runCLI(t, `{"applicable": true}`, "kazan", "compliance", "requirement", "applicability", "set", idA516,
		"--framework", "ISO27001:2022")
	if err != nil || out != "Requirement A.5.16 Identity management: applicable yes\n" {
		t.Errorf("out %q err %v", out, err)
	}
	if body := api.Request(route).Body; body != `{"applicable":true}` {
		t.Errorf("body = %s", body)
	}
}

func TestApplicabilitySetExcludes(t *testing.T) {
	api := newApplicabilityAPI(t)
	route := applicabilityRoute(idA813)
	api.Respond(route, http.StatusOK, `{"data":`+strings.Replace(withJustification(a813JSON, false, "Stateless"),
		`"PARTIALLY_IMPLEMENTED"`, `"NOT_APPLICABLE"`, 1)+`}`)
	out, _, err := runCLI(t, `{"applicable": false, "justification": "Stateless"}`,
		"kazan", "compliance", "requirement", "applicability", "set", "a.8.13")
	if err != nil || out != "Requirement A.8.13 Information backup: applicable no (Justification: Stateless)\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request(route).Body; body != `{"applicable":false,"justification":"Stateless"}` {
		t.Errorf("body = %s", body)
	}
}

// The CLI leaves the rule to the API, so an exclusion without a justification is sent and the
// API's refusal is what the user sees.
func TestApplicabilitySetExclusionWithoutJustificationShowsAPIError(t *testing.T) {
	api := newApplicabilityAPI(t)
	route := applicabilityRoute(idA813)
	api.Respond(route, http.StatusUnprocessableEntity, `{"success":false,"message":"Validation failed",`+
		`"error":{"code":"KAZ_VAL_067","message":"A requirement that does not apply needs a justification"}}`)
	_, _, err := runCLI(t, `{"applicable": false}`, "kazan", "compliance", "requirement", "applicability", "set", "A.8.13")
	if err == nil || err.Error() != "KAZ_VAL_067: A requirement that does not apply needs a justification" {
		t.Errorf("err = %v", err)
	}
	if body := api.Request(route).Body; body != `{"applicable":false}` {
		t.Errorf("body = %s", body)
	}
}

func TestApplicabilitySetJSONIsThePut(t *testing.T) {
	api := newApplicabilityAPI(t)
	api.Respond(applicabilityRoute(idA516), http.StatusOK, `{"data":`+a516JSON+`}`)
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	if _, _, err := runCLI(t, `{"applicable": true}`, "kazan", "compliance", "requirement", "applicability", "set", "A.5.16"); err != nil {
		t.Fatal(err)
	}
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	if out := buf.String(); !strings.HasPrefix(out, "{\n  \"id\": \""+idA516+"\"") {
		t.Errorf("out %s", out)
	}
}

func TestApplicabilitySetRefusals(t *testing.T) {
	for name, tc := range map[string]struct {
		stdin string
		want  string
	}{
		"empty stdin":     {"", "no JSON on stdin"},
		"not an object":   {`[true]`, "stdin must hold one JSON object, not an array"},
		"unknown field":   {`{"applicable": false, "reason": "x"}`, `unknown field "reason"`},
		"flag typo":       {`{"applicable": true, "justifcation": "x"}`, `Did you mean "justification"?`},
		"no applicable":   {`{"justification": "x"}`, `"applicable" is required: true or false`},
		"null applicable": {`{"applicable": null}`, `"applicable" is required: true or false`},
		"text applicable": {`{"applicable": "false"}`, `"applicable" is required: true or false`},
	} {
		t.Run(name, func(t *testing.T) {
			api := newApplicabilityAPI(t)
			_, _, err := runCLI(t, tc.stdin, "kazan", "compliance", "requirement", "applicability", "set", "A.8.13")
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Errorf("err = %v", err)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestApplicabilitySetOldFlagsAreGone(t *testing.T) {
	newApplicabilityAPI(t)
	for _, flag := range []string{"--applicable=true", "--justification=x"} {
		_, _, err := runCLI(t, `{"applicable": true}`, "kazan", "compliance", "requirement", "applicability", "set", "A.8.13", flag)
		if err == nil || !strings.Contains(err.Error(), "unknown flag") {
			t.Errorf("%s: err = %v", flag, err)
		}
	}
}

func TestApplicabilitySetWithTerminalStdinRefuses(t *testing.T) {
	api := newApplicabilityAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	_, _, err := runCLI(t, "", "kazan", "compliance", "requirement", "applicability", "set", "A.8.13")
	if err == nil || !strings.Contains(err.Error(), "no JSON on stdin") {
		t.Errorf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestApplicabilitySetNotFoundIsExact(t *testing.T) {
	api := newApplicabilityAPI(t)
	// A.8.1 is a prefix of A.8.13 and A.8.130, never a match.
	_, _, err := runCLI(t, `{"applicable": true}`, "kazan", "compliance", "requirement", "applicability", "set", "A.8.1")
	if err == nil || err.Error() != "KAZ_NOT_024: requirement A.8.1 not found" {
		t.Errorf("err = %v", err)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + requirementsURL}) {
		t.Errorf("calls = %v", calls)
	}
}
