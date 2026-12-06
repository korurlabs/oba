package compliance

import (
	"net/http"
	"strings"
	"testing"
)

func TestControlOutcomeValueLast(t *testing.T) {
	api := newAPI(t)
	api.Respond(controlRoute("PUT", idBackup, "/outcome"), http.StatusOK,
		`{"data":`+strings.Replace(strings.Replace(backupJSON, `"TODO"`, `"FAIL"`, 1), `"NOT_STARTED"`, `"DONE"`, 1)+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "control", "outcome", "backups", "tested", "fail")
	if err != nil || out != `Control KCTL-02 "Backups tested" (`+idBackup+"): outcome FAIL, status DONE\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request(controlRoute("PUT", idBackup, "/outcome")).Body; body != `{"outcome":"FAIL","version":7}` {
		t.Errorf("body = %s", body)
	}
}

func TestControlOutcomeRefusals(t *testing.T) {
	api := newAPI(t)
	_, _, err := runCLI(t, "", "kazan", "compliance", "control", "outcome", "MFA", "enforced", "passed")
	if err == nil || !strings.HasPrefix(err.Error(), `invalid outcome "passed": use one of TODO, PASS,`) {
		t.Errorf("err = %v", err)
	}
	if _, _, err := runCLI(t, "", "kazan", "compliance", "control", "outcome", "PASS"); err == nil {
		t.Error("one argument: want a usage error")
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestControlOutcomeSendsTheVersionRead(t *testing.T) {
	api := newAPI(t)
	api.Respond(controlRoute("PUT", idMFA, "/outcome"), http.StatusOK, `{"data":`+mfaJSON+`}`)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "control", "outcome", "KCTL-01", "pass"); err != nil {
		t.Fatal(err)
	}
	// The key finds the id in the list; the version comes from the control's detail.
	calls := api.Calls()
	if len(calls) != 3 || calls[0] != "GET "+controlsURL || calls[1] != controlRoute("GET", idMFA, "") ||
		calls[2] != controlRoute("PUT", idMFA, "/outcome") {
		t.Errorf("calls = %v", calls)
	}
	if body := api.Request(controlRoute("PUT", idMFA, "/outcome")).Body; body != `{"outcome":"PASS","version":3}` {
		t.Errorf("body = %s", body)
	}
}

func TestControlOutcomeStaleVersionPrintsReloadHint(t *testing.T) {
	api := newAPI(t)
	api.Respond(controlRoute("PUT", idMFA, "/outcome"), http.StatusConflict, staleJSON)
	_, _, err := runCLI(t, "", "kazan", "compliance", "control", "outcome", "KCTL-01", "pass")
	if err == nil || err.Error() != staleMessage {
		t.Errorf("err = %v", err)
	}
}
