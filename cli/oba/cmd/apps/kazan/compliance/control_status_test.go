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
	if body := api.Request(controlRoute("PUT", idBackup, "/status")).Body; body != `{"status":"IN_PROGRESS"}` {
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
