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
	if body := api.Request(controlRoute("PUT", idBackup, "/outcome")).Body; body != `{"outcome":"FAIL"}` {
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
