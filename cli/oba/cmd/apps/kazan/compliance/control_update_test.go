package compliance

import (
	"net/http"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

// staleJSON is the API's refusal of a write based on an older version than the stored 4.
const staleJSON = `{"success":false,"error":{"code":"KAZ_STA_031","message":"The control was changed by someone else",` +
	`"errorValues":{"controlId":"` + idMFA + `","version":4}}}`

const staleMessage = "control KCTL-01 changed since you read it (now version 4), run get again"

// newUpdateAPI is newAPI that also serves the control update request schema. The detail of KCTL-01
// serves the NIS2 requirement only.
func newUpdateAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	api := newAPI(t)
	api.ServeDocs("testdata/api-docs-control-update.json")
	return api
}

func updatedMFA() string {
	return `{"data":` + strings.Replace(strings.Replace(mfaJSON, `"weight":10`, `"weight":20`, 1), `"version":3`, `"version":4`, 1) + `}`
}

// The body is the detail's fields, version and requirement ids with the given keys laid over them.
func TestControlUpdateSendsTheDetailWithTheGivenKeys(t *testing.T) {
	api := newUpdateAPI(t)
	api.Respond(controlRoute("PUT", idMFA, ""), http.StatusOK, updatedMFA())
	out, _, err := runCLI(t, `{"version": 3, "weight": 20, "description": null}`,
		"kazan", "compliance", "control", "update", "KCTL-01")
	if err != nil || out != `Updated control KCTL-01 "MFA enforced" (`+idMFA+") (version 4)\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	want := `{"category":"IDENTITY","description":null,"expected":"Every account signs in with MFA",` +
		`"name":"MFA enforced","outcome":"PASS","requirementIds":["` + idNIS2 + `"],"version":3,"weight":20}`
	if body := api.Request(controlRoute("PUT", idMFA, "")).Body; body != want {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + controlsURL, controlRoute("GET", idMFA, ""),
		controlRoute("PUT", idMFA, "")}) {
		t.Errorf("calls = %v", calls)
	}
}

// The links come from the control's detail, over every framework, and never from the requirement list.
func TestControlUpdateKeepsTheDetailsRequirementIDs(t *testing.T) {
	api := newUpdateAPI(t)
	linked := strings.Replace(mfaJSON, `["`+idNIS2+`"]`, `["`+idA516+`","`+idNIS2+`"]`, 1)
	api.Respond(controlRoute("GET", idMFA, ""), http.StatusOK, `{"data":`+linked+`}`)
	api.Respond(controlRoute("PUT", idMFA, ""), http.StatusOK, updatedMFA())
	if _, _, err := runCLI(t, `{"version": 3, "name": "MFA everywhere"}`, "kazan", "compliance", "control", "update", "KCTL-01"); err != nil {
		t.Fatal(err)
	}
	want := `{"category":"IDENTITY","description":"Why","expected":"Every account signs in with MFA",` +
		`"name":"MFA everywhere","outcome":"PASS","requirementIds":["` + idA516 + `","` + idNIS2 + `"],"version":3,"weight":10}`
	if body := api.Request(controlRoute("PUT", idMFA, "")).Body; body != want {
		t.Errorf("body = %s", body)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "GET "+requirementsURL) {
			t.Errorf("unexpected call %s", call)
		}
	}
}

func TestControlUpdateSendsRequirementIDsFromStdin(t *testing.T) {
	api := newUpdateAPI(t)
	api.Respond(controlRoute("PUT", idMFA, ""), http.StatusOK, updatedMFA())
	if _, _, err := runCLI(t, `{"version": 3, "requirementIds": []}`, "kazan", "compliance", "control", "update", "KCTL-01"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request(controlRoute("PUT", idMFA, "")).Body; !strings.Contains(body, `"requirementIds":[]`) ||
		!strings.Contains(body, `"weight":10`) {
		t.Errorf("body = %s", body)
	}
}

func TestControlUpdateSameRequirementSetSendsNothing(t *testing.T) {
	api := newUpdateAPI(t)
	out, _, err := runCLI(t, `{"version": 3, "requirementIds": ["`+strings.ToUpper(idNIS2)+`","`+idNIS2+`"]}`,
		"kazan", "compliance", "control", "update", "KCTL-01")
	if err != nil || !strings.HasPrefix(out, "Nothing to update:") {
		t.Fatalf("out %q err %v", out, err)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "PUT") {
			t.Errorf("unexpected call %s", call)
		}
	}
}

func TestControlUpdateTakesThePrintedControl(t *testing.T) {
	api := newUpdateAPI(t)
	api.Respond(controlRoute("PUT", idMFA, ""), http.StatusOK, updatedMFA())
	edited := strings.Replace(mfaJSON, `"weight":10`, `"weight":20`, 1)
	if _, _, err := runCLI(t, edited, "kazan", "compliance", "control", "update", "KCTL-01"); err != nil {
		t.Fatal(err)
	}
	body := api.Request(controlRoute("PUT", idMFA, "")).Body
	for _, want := range []string{`"version":3`, `"weight":20`} {
		if !strings.Contains(body, want) {
			t.Errorf("body lacks %s: %s", want, body)
		}
	}
	for _, unwanted := range []string{`"id"`, `"key"`, `"number"`, `"updatedAt"`, `"status"`} {
		if strings.Contains(body, unwanted) {
			t.Errorf("body has %s: %s", unwanted, body)
		}
	}
}

func TestControlUpdateUnchangedPrintedControlSendsNothing(t *testing.T) {
	api := newUpdateAPI(t)
	out, _, err := runCLI(t, mfaJSON, "kazan", "compliance", "control", "update", "KCTL-01")
	if err != nil || out != `Nothing to update: control KCTL-01 "MFA enforced" (`+idMFA+") already has these values.\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "PUT") {
			t.Errorf("unexpected call %s", call)
		}
	}
}

func TestControlUpdateStaleVersionPrintsReloadHint(t *testing.T) {
	api := newUpdateAPI(t)
	api.Respond(controlRoute("PUT", idMFA, ""), http.StatusConflict, staleJSON)
	_, _, err := runCLI(t, `{"version": 3, "weight": 20}`, "kazan", "compliance", "control", "update", "KCTL-01")
	if err == nil || err.Error() != staleMessage || client.ExitCode(err) != 1 {
		t.Errorf("err %v exit %d", err, client.ExitCode(err))
	}
}

func TestControlUpdateRefusalsBeforeAnyWrite(t *testing.T) {
	for name, tc := range map[string]struct {
		stdin string
		want  string
	}{
		"no version":      {`{"weight": 20}`, `"version" is required`},
		"null version":    {`{"version": null, "weight": 20}`, `"version" is required`},
		"text version":    {`{"version": "3", "weight": 20}`, `"version" is required`},
		"only version":    {`{"version": 3}`, terminal.ErrNothingToUpdate.Error()},
		"unknown field":   {`{"version": 3, "wieght": 20}`, `Did you mean "weight"?`},
		"another control": {strings.Replace(mfaJSON, "KCTL-01", "KCTL-02", 1), "the argument names control KCTL-01"},
		"empty object":    {`{}`, terminal.ErrNothingToUpdate.Error()},
		"null links":      {`{"version": 3, "requirementIds": null}`, `"requirementIds" must be the control's full list`},
		"text links":      {`{"version": 3, "requirementIds": "` + idNIS2 + `"}`, `"requirementIds" must be the control's full list`},
	} {
		t.Run(name, func(t *testing.T) {
			api := newUpdateAPI(t)
			_, _, err := runCLI(t, tc.stdin, "kazan", "compliance", "control", "update", "KCTL-01")
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Errorf("err = %v", err)
			}
			for _, call := range api.Calls() {
				if strings.HasPrefix(call, "PUT") {
					t.Errorf("unexpected call %s", call)
				}
			}
		})
	}
}

func TestControlUpdateOldFlagsAreGone(t *testing.T) {
	newUpdateAPI(t)
	_, _, err := runCLI(t, `{"version": 3, "weight": 20}`, "kazan", "compliance", "control", "update", "KCTL-01", "--weight", "20")
	if err == nil || !strings.Contains(err.Error(), "unknown flag") {
		t.Errorf("err = %v", err)
	}
}

func TestControlUpdateWithTerminalStdinRefuses(t *testing.T) {
	api := newUpdateAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	_, _, err := runCLI(t, "", "kazan", "compliance", "control", "update", "KCTL-01")
	if err == nil || !strings.Contains(err.Error(), "no JSON on stdin") || len(api.Calls()) != 0 {
		t.Errorf("err %v calls %v", err, api.Calls())
	}
}

func TestControlUpdateUnknownIDExitsTwo(t *testing.T) {
	api := newUpdateAPI(t)
	const other = "c0000000-0000-4000-8000-000000000099"
	api.Respond(controlRoute("GET", other, ""), http.StatusNotFound, `{"error":{"code":"KAZ_NOT_020","message":"Control not found"}}`)
	_, _, err := runCLI(t, `{"version": 3, "weight": 20}`, "kazan", "compliance", "control", "update", other)
	if client.ExitCode(err) != 2 {
		t.Errorf("err %v exit %d", err, client.ExitCode(err))
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "PUT") {
			t.Errorf("unexpected call %s", call)
		}
	}
}
