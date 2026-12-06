package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

func TestControlUpdateMergesGivenKeysAndKeepsTheOutcome(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond(controlRoute("PUT", idMFA, ""), http.StatusOK, `{"data":`+mfaJSON+`}`)
	out, _, err := runCLI(t, `{"weight": 20, "description": null}`, "kazan", "compliance", "control", "update",
		"MFA", "enforced")
	if err != nil || out != `Updated control KCTL-01 "MFA enforced" (`+idMFA+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	// The status goes as null, so the API keeps the stored one while the outcome is unchanged.
	want := `{"category":"IDENTITY","description":null,"expected":"Every account signs in with MFA",` +
		`"name":"MFA enforced","outcome":"PASS","status":null,"weight":20}`
	if body := api.Request(controlRoute("PUT", idMFA, "")).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestControlUpdateByKeySendsAGivenStatus(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+controlsURL+"?key=KCTL-02", http.StatusOK, `{"data":[`+backupJSON+`]}`)
	api.Respond(controlRoute("PUT", idBackup, ""), http.StatusOK, `{"data":`+backupJSON+`}`)
	if _, _, err := runCLI(t, `{"outcome":"FAIL","status":"IN_PROGRESS"}`, "kazan", "compliance", "control", "update",
		"kctl-02"); err != nil {
		t.Fatal(err)
	}
	want := `{"category":null,"description":null,"expected":"A restore ran this quarter","name":"Backups tested",` +
		`"outcome":"FAIL","status":"IN_PROGRESS","weight":5}`
	if body := api.Request(controlRoute("PUT", idBackup, "")).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestControlUpdateEqualValuesSendsNoPut(t *testing.T) {
	api := newWriteAPI(t)
	out, _, err := runCLI(t, `{"weight": 10, "name": "MFA enforced"}`, "kazan", "compliance", "control", "update",
		"MFA enforced")
	if err != nil {
		t.Fatal(err)
	}
	if out != `Nothing to update: KCTL-01 "MFA enforced" (`+idMFA+") already has these values.\n" {
		t.Errorf("out = %q", out)
	}
	if calls := api.Calls(); len(calls) != 1 || calls[0] != "GET "+controlsURL {
		t.Errorf("calls = %v", calls)
	}
}

func TestControlUpdateRefusals(t *testing.T) {
	tests := []struct {
		name, stdin, want string
	}{
		{"empty object", `{}`, terminal.ErrNothingToUpdate.Error()},
		{"invalid JSON", `{"weight": 20`, "stdin is not valid JSON"},
		{"unknown key", `{"wieght": 20}`, `unknown field "wieght". Did you mean "weight"?`},
		{"old flag shape", `--weight 20`, "stdin is not valid JSON"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newWriteAPI(t)
			_, _, err := runCLI(t, tt.stdin, "kazan", "compliance", "control", "update", "MFA enforced")
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestControlUpdateUnlistedIDExitsTwo(t *testing.T) {
	api := newWriteAPI(t)
	const other = "c0000000-0000-4000-8000-000000000099"
	_, _, err := runCLI(t, `{"weight": 20}`, "kazan", "compliance", "control", "update", other)
	if client.ExitCode(err) != 2 {
		t.Errorf("err %v exit %d", err, client.ExitCode(err))
	}
	for _, call := range api.Calls() {
		if call != "GET "+controlsURL {
			t.Errorf("unexpected call %s", call)
		}
	}
}
