package compliance

import (
	"net/http"
	"strings"
	"testing"
)

func TestControlStatusBody(t *testing.T) {
	api := newAPI(t)
	api.Respond(controlRoute("PUT", idBackup, "/status"), http.StatusOK,
		`{"data":`+strings.Replace(backupJSON, `"NOT_STARTED"`, `"IN_PROGRESS"`, 1)+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "control", "status", "Backups", "tested", "in-progress")
	if err != nil || out != `Control KCTL-02 "Backups tested" (`+idBackup+"): status IN_PROGRESS\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request(controlRoute("PUT", idBackup, "/status")).Body; body != `{"status":"IN_PROGRESS","version":7}` {
		t.Errorf("body = %s", body)
	}
}

func TestControlStatusInvalidBeforeAnyCall(t *testing.T) {
	api := newAPI(t)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "control", "status", "Backups tested", "open"); err == nil ||
		len(api.Calls()) != 0 {
		t.Errorf("err %v calls %v", err, api.Calls())
	}
}

func TestControlStatusSendsTheVersionRead(t *testing.T) {
	api := newAPI(t)
	api.Respond(controlRoute("PUT", idMFA, "/status"), http.StatusOK, `{"data":`+mfaJSON+`}`)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "control", "status", "KCTL-01", "done"); err != nil {
		t.Fatal(err)
	}
	// The key finds the id in the list; the version comes from the control's detail.
	calls := api.Calls()
	if len(calls) != 3 || calls[0] != "GET "+controlsURL || calls[1] != controlRoute("GET", idMFA, "") ||
		calls[2] != controlRoute("PUT", idMFA, "/status") {
		t.Errorf("calls = %v", calls)
	}
	if body := api.Request(controlRoute("PUT", idMFA, "/status")).Body; body != `{"status":"DONE","version":3}` {
		t.Errorf("body = %s", body)
	}
}

func TestControlStatusStaleVersionPrintsReloadHint(t *testing.T) {
	api := newAPI(t)
	api.Respond(controlRoute("PUT", idMFA, "/status"), http.StatusConflict, staleJSON)
	_, _, err := runCLI(t, "", "kazan", "compliance", "control", "status", "KCTL-01", "done")
	if err == nil || err.Error() != staleMessage {
		t.Errorf("err = %v", err)
	}
}
