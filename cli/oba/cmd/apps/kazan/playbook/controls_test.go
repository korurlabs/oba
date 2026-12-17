package playbook

import (
	"io"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	controlsURL = "/kazan/compliance/controls"
	kctl12List  = `{"data":[{"id":"` + idKCTL12 + `","key":"KCTL-12","name":"Restore tests"}]}`
	kctl7List   = `{"data":[{"id":"` + idKCTL7 + `","key":"KCTL-07","name":"Backups"}]}`
	bothList    = `{"data":[{"id":"` + idKCTL7 + `","key":"KCTL-07","name":"Backups"},` +
		`{"id":"` + idKCTL12 + `","key":"KCTL-12","name":"Restore tests"}]}`
)

// controlsAPI answers the exact key filter of KCTL-12 and, for an id, the whole control list.
func controlsAPI(api *clitest.MockAPI) {
	api.Handle("GET "+controlsURL, func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		if r.URL.Query().Get("key") == "KCTL-12" {
			_, _ = io.WriteString(w, kctl12List)
			return
		}
		_, _ = io.WriteString(w, bothList)
	})
}

func TestGetPrintsTheControlsAndTheAssetsOfTheRunbooks(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, listURL, "KPBK-01", kpbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, kpbk1Body)
	out, _, err := runCLI(t, "", "kazan", "playbook", "get", "KPBK-01")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "\nControls (1):\n  KCTL-07  Backups\n\nAssets (1):\n  KAST-03  Production database\n") {
		t.Errorf("out = %s", out)
	}
}

func TestGetWithoutControlsOrAssetsSaysNone(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, listURL, "KPBK-01", kpbk1List)
	bare := strings.Replace(strings.Replace(kpbk1Body,
		`"controls":[{"id":"`+idKCTL7+`","key":"KCTL-07","name":"Backups","outcome":"EFFECTIVE"}]`, `"controls":[]`, 1),
		`"assets":[{"id":"`+idKAST3+`","key":"KAST-03","name":"Production database","criticality":"HIGH"}]`, `"assets":[]`, 1)
	api.Respond("GET "+itemURL, http.StatusOK, bare)
	out, _, err := runCLI(t, "", "kazan", "playbook", "get", "KPBK-01")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "\nControls: none\n\nAssets: none\n") {
		t.Errorf("out = %s", out)
	}
}

// A control key resolves through the exact key filter and an id is sent as given, in lower case;
// the set goes out sorted and each control once.
func TestCreateSendsTheResolvedControls(t *testing.T) {
	api := newPlaybookAPI(t)
	runbookKRBK1(t, api)
	controlsAPI(api)
	api.Respond("POST "+listURL, http.StatusCreated, kpbk1Body)
	_, _, err := runCLI(t, "", "kazan", "playbook", "create", "--title", "Ransomware", "--runbook", "KRBK-01",
		"--control", "kctl-12", "--control", strings.ToUpper(idKCTL7), "--control", idKCTL7)
	if err != nil {
		t.Fatal(err)
	}
	body := api.Request("POST " + listURL).Body
	if !strings.Contains(body, `"controlIds":["`+idKCTL7+`","`+idKCTL12+`"]`) {
		t.Errorf("body = %s", body)
	}
}

func TestCreateControlRefusalsMakeNoCall(t *testing.T) {
	tests := []struct {
		name, want string
		args       []string
	}{
		{"control name", `--control 1: "Backups" is not a control key, such as KCTL-07, nor an id`, []string{"--control", "Backups"}},
		{"blank control", "--control 1 is blank", []string{"--control", " "}},
		{"too many controls", "a playbook has at most 50 controls, got 51", strings.Fields(strings.Repeat("--control KCTL-07 ", 51))},
		{"no clear on create", "unknown flag: --clear-controls", []string{"--clear-controls"}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newPlaybookAPI(t)
			args := append([]string{"kazan", "playbook", "create", "--title", "t", "--runbook", "KRBK-01"}, tt.args...)
			_, _, err := runCLI(t, "", args...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestCreateUnknownControlExits2BeforeTheWrite(t *testing.T) {
	api := newPlaybookAPI(t)
	runbookKRBK1(t, api)
	respondByKey(t, api, controlsURL, "KCTL-09", noneList)
	_, _, err := runCLI(t, "", "kazan", "playbook", "create", "--title", "t", "--runbook", "KRBK-01", "--control", "KCTL-09")
	if err == nil || !strings.HasPrefix(err.Error(), "--control 1: ") {
		t.Fatalf("err = %v", err)
	}
	noWrite(t, api)
}

func TestCreateControlRefusedByTheAPINamesTheIDs(t *testing.T) {
	api := newPlaybookAPI(t)
	runbookKRBK1(t, api)
	controlsAPI(api)
	api.Respond("POST "+listURL, http.StatusBadRequest, `{"error":{"code":"KAZ_VAL_108",`+
		`"message":"Every control must be a control of this organization.","errorValues":{"controlIds":["`+idKCTL12+`"]}}}`)
	_, _, err := runCLI(t, "", "kazan", "playbook", "create", "--title", "t", "--runbook", "KRBK-01", "--control", idKCTL12)
	if err == nil || !strings.HasPrefix(err.Error(), "not saved: no control of this organization has the id "+idKCTL12+";") ||
		!strings.Contains(err.Error(), "KAZ_VAL_108") {
		t.Fatalf("err = %v", err)
	}
}

// --control alone is enough for an update and replaces the whole set; the title, description and
// runbooks go back as read.
func TestUpdateControlsReplaceTheSetAndKeepTheRest(t *testing.T) {
	api := updateAPI(t)
	respondByKey(t, api, controlsURL, "KCTL-12", kctl12List)
	if _, _, err := runCLI(t, "", "kazan", "playbook", "update", "KPBK-01", "--control", "KCTL-12"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + itemURL).Body
	for _, want := range []string{`"controlIds":["` + idKCTL12 + `"]`, `"title":"Ransomware"`,
		`"runbookIds":["` + idKRBK1 + `","` + idKRBK4 + `"]`, `"version":3`} {
		if !strings.Contains(body, want) {
			t.Errorf("body lacks %s: %s", want, body)
		}
	}
}

func TestUpdateClearControlsSendsAnEmptySet(t *testing.T) {
	api := updateAPI(t)
	if _, _, err := runCLI(t, "", "kazan", "playbook", "update", "KPBK-01", "--clear-controls"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("PUT " + itemURL).Body; !strings.Contains(body, `"controlIds":[]`) {
		t.Errorf("body = %s", body)
	}
}

func TestUpdateWithTheStoredControlsSendsNoPut(t *testing.T) {
	api := updateAPI(t)
	respondByKey(t, api, controlsURL, "KCTL-07", kctl7List)
	out, _, err := runCLI(t, "", "kazan", "playbook", "update", "KPBK-01", "--control", "KCTL-07")
	if err != nil || !strings.HasPrefix(out, "Nothing to update:") {
		t.Fatalf("out = %q, err = %v", out, err)
	}
	noWrite(t, api)
}

func TestUpdateControlRefusedByTheAPINamesTheIDs(t *testing.T) {
	api := updateAPI(t)
	controlsAPI(api)
	api.Respond("PUT "+itemURL, http.StatusBadRequest, `{"error":{"code":"KAZ_VAL_108",`+
		`"message":"Every control must be a control of this organization.","errorValues":{"controlIds":["`+idKCTL12+`"]}}}`)
	_, _, err := runCLI(t, "", "kazan", "playbook", "update", "KPBK-01", "--control", idKCTL12)
	if err == nil || !strings.HasPrefix(err.Error(), "not saved: no control of this organization has the id "+idKCTL12+";") {
		t.Fatalf("err = %v", err)
	}
}

func TestUpdateControlAndClearControlsAreRefusedBeforeAnyCall(t *testing.T) {
	api := newPlaybookAPI(t)
	_, _, err := runCLI(t, "", "kazan", "playbook", "update", "KPBK-01", "--control", "KCTL-12", "--clear-controls")
	if err == nil || !strings.Contains(err.Error(), "--control and --clear-controls exclude each other") {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}
