package compliance

import (
	"net/http"
	"net/url"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const idTwin = "c0000000-0000-4000-8000-000000000003"

// A key goes to the exact key filter of the list, upper-cased, never to search; the item, not the
// list, is the --json result.
func TestControlGetByKeyUsesTheKeyFilter(t *testing.T) {
	api := newAPI(t)
	var query url.Values
	api.Handle("GET "+controlsURL, func(w http.ResponseWriter, r *http.Request) {
		query = r.URL.Query()
		clitest.WriteJSON(w, `{"data":[`+backupRowJSON+`]}`)
	})
	out, err := runJSON(t, "kazan", "compliance", "control", "get", "kctl-02")
	if err != nil {
		t.Fatal(err)
	}
	if query.Get("key") != "KCTL-02" || len(query) != 1 {
		t.Errorf("query = %v", query)
	}
	// The key is resolved to the id through the list, then the detail is read; the detail is the result.
	if !strings.HasPrefix(strings.TrimSpace(out), "{") || !strings.Contains(out, `"key": "KCTL-02"`) ||
		!strings.Contains(out, `"version": 7`) {
		t.Errorf("out = %s", out)
	}
	if calls := api.Calls(); len(calls) != 2 || calls[0] != "GET "+controlsURL ||
		calls[1] != controlRoute("GET", idBackup, "") {
		t.Errorf("calls = %v", calls)
	}
	text, _, err := runCLI(t, "", "kazan", "compliance", "control", "get", "KCTL-02")
	if err != nil || !strings.HasPrefix(text, "Key:          KCTL-02\nName:         Backups tested\n") {
		t.Errorf("out %q err %v", text, err)
	}
}

func TestControlGetUnknownKeyExitsTwo(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+controlsURL, http.StatusOK, `{"data":[]}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "control", "get", "KCTL-99")
	if err == nil || err.Error() != "KAZ_NOT_020: control KCTL-99 not found in this organization" ||
		client.ExitCode(err) != 2 {
		t.Errorf("err %v exit %d", err, client.ExitCode(err))
	}
	_, _, err = runCLI(t, "", "kazan", "compliance", "control", "get", "KCTL-7")
	if err == nil || !strings.HasSuffix(err.Error(), "; keys have at least two digits, such as KCTL-07") {
		t.Errorf("err = %v", err)
	}
}

// Two controls answered for one key are refused, not guessed between.
func TestControlGetAmbiguousKeyIsRefused(t *testing.T) {
	api := newAPI(t)
	twin := strings.Replace(strings.Replace(backupRowJSON, "KCTL-02", "KCTL-01", 1), idBackup, idTwin, 1)
	api.Respond("GET "+controlsURL, http.StatusOK, `{"data":[`+mfaRowJSON+`,`+twin+`]}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "control", "get", "KCTL-01")
	if err == nil || !strings.Contains(err.Error(), "2 controls have key KCTL-01, so it is ambiguous") ||
		!strings.Contains(err.Error(), idMFA) || !strings.Contains(err.Error(), idTwin) {
		t.Errorf("err = %v", err)
	}
}

func TestControlGetBareNumberIsRefused(t *testing.T) {
	api := newAPI(t)
	calls := len(api.Calls())
	_, _, err := runCLI(t, "", "kazan", "compliance", "control", "get", "7")
	if err == nil || err.Error() != `"7" is a number, not a key: pass the whole key, such as KCTL-07` ||
		len(api.Calls()) != calls {
		t.Errorf("err %v calls %v", err, api.Calls())
	}
}

// A change by key resolves through the key filter and sends the change to the control's id.
func TestControlStatusByKey(t *testing.T) {
	api := newAPI(t)
	api.Handle("GET "+controlsURL, func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Query().Get("key") != "KCTL-02" {
			t.Errorf("query = %s", r.URL.RawQuery)
		}
		clitest.WriteJSON(w, `{"data":[`+backupRowJSON+`]}`)
	})
	api.Respond(controlRoute("PUT", idBackup, "/status"), http.StatusOK, `{"data":`+backupJSON+`}`)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "control", "status", "KCTL-02", "in-progress"); err != nil {
		t.Fatal(err)
	}
}
