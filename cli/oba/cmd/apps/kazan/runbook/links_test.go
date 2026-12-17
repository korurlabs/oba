package runbook

import (
	"io"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	controlsURL = "/kazan/compliance/controls"
	assetURL    = "/kazan/compliance/assets/" + idKAST3
	kctl12List  = `{"data":[{"id":"` + idKCTL12 + `","key":"KCTL-12","name":"Restore tests"}]}`
	kast3Body   = `{"data":{"id":"` + idKAST3 + `","key":"KAST-03","name":"Production database","status":"ACTIVE"}}`
	stdinCreate = `{"title":"Restore database","steps":[{"title":"a","instructions":"b","expectedOutcome":"c"}]}`
)

func TestGetPrintsTheLinkedControlsAndAssets(t *testing.T) {
	api := newRunbookAPI(t)
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, krbk1Body)
	out, _, err := runCLI(t, "", "kazan", "runbook", "get", "KRBK-01")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "\nControls (1):\n  KCTL-07  Backups\n\nAssets (1):\n  KAST-03  Production database\n") {
		t.Errorf("out = %s", out)
	}
}

func TestGetWithoutLinksSaysNone(t *testing.T) {
	api := newRunbookAPI(t)
	respondByKey(t, api, "KRBK-01", krbk1List)
	bare := strings.Replace(strings.Replace(krbk1Body, `"controls":[{"id":"`+idKCTL7+`","key":"KCTL-07","name":"Backups","outcome":"EFFECTIVE"}]`,
		`"controls":[]`, 1), `"assets":[{"id":"`+idKAST3+`","key":"KAST-03","name":"Production database","criticality":"HIGH"}]`, `"assets":[]`, 1)
	api.Respond("GET "+itemURL, http.StatusOK, bare)
	out, _, err := runCLI(t, "", "kazan", "runbook", "get", "KRBK-01")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "\nControls: none\n\nAssets: none\n") {
		t.Errorf("out = %s", out)
	}
}

// A control key resolves through the exact key filter and an asset id through its detail; both go
// out as the whole sets.
func TestCreateSendsTheResolvedControlsAndAssets(t *testing.T) {
	api := newRunbookAPI(t)
	api.Respond("GET "+controlsURL+"?key=KCTL-12", http.StatusOK, kctl12List)
	api.Respond("GET "+assetURL, http.StatusOK, kast3Body)
	api.Respond("POST "+listURL, http.StatusCreated, krbk1Body)
	_, _, err := runCLI(t, stdinCreate, "kazan", "runbook", "create", "--control", "kctl-12", "--asset", idKAST3)
	if err != nil {
		t.Fatal(err)
	}
	body := api.Request("POST " + listURL).Body
	if !strings.Contains(body, `"controlIds":["`+idKCTL12+`"]`) || !strings.Contains(body, `"assetIds":["`+idKAST3+`"]`) {
		t.Errorf("body = %s", body)
	}
}

func TestCreateLinkRefusalsBeforeAnyCall(t *testing.T) {
	tests := []struct {
		name, stdin, want string
		args              []string
	}{
		{"control name", stdinCreate, `"Backups" is not a control key, such as KCTL-07, nor an id`, []string{"--control", "Backups"}},
		{"asset name", stdinCreate, `"Production database" is not a asset key`, []string{"--asset", "Production database"}},
		{"blank control", stdinCreate, "--control 1 is blank", []string{"--control", " "}},
		{"flag and key", `{"title":"x","steps":[],"controlIds":[]}`, "either as --control or as controlIds, not both",
			[]string{"--control", "KCTL-12"}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newRunbookAPI(t)
			_, _, err := runCLI(t, tt.stdin, append([]string{"kazan", "runbook", "create"}, tt.args...)...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestCreateControlRefusedByTheAPINamesTheIDs(t *testing.T) {
	api := newRunbookAPI(t)
	api.Respond("POST "+listURL, http.StatusBadRequest, `{"error":{"code":"KAZ_VAL_106",`+
		`"message":"Every control must be a control of this organization.","errorValues":{"controlIds":["`+idKCTL12+`"]}}}`)
	stdin := `{"title":"x","steps":[{"title":"a","instructions":"b","expectedOutcome":"c"}],"controlIds":["` + idKCTL12 + `"]}`
	_, _, err := runCLI(t, stdin, "kazan", "runbook", "create")
	if err == nil || !strings.HasPrefix(err.Error(), "not saved: no control of this organization has the id "+idKCTL12+";") ||
		!strings.Contains(err.Error(), "KAZ_VAL_106") {
		t.Fatalf("err = %v", err)
	}
}

// A plain update sends the stored links back, so that changing the title never unlinks them.
func TestUpdateWithFlagsOnlyReplacesOneSetAndKeepsTheOther(t *testing.T) {
	api := newRunbookAPI(t)
	api.Respond("GET "+controlsURL+"?key=KCTL-12", http.StatusOK, kctl12List)
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, krbk1Body)
	api.Respond("PUT "+itemURL, http.StatusOK, krbk1Body)
	_, _, err := runCLI(t, "", "kazan", "runbook", "update", "KRBK-01", "--control", "KCTL-12", "--control", "KCTL-12")
	if err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + itemURL).Body
	if !strings.Contains(body, `"controlIds":["`+idKCTL12+`"]`) || !strings.Contains(body, `"assetIds":["`+idKAST3+`"]`) ||
		!strings.Contains(body, `"title":"Restore database"`) {
		t.Errorf("body = %s", body)
	}
}

func TestUpdateOnTerminalClearsAssets(t *testing.T) {
	api := newRunbookAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, krbk1Body)
	api.Respond("PUT "+itemURL, http.StatusOK, krbk1Body)
	if _, _, err := runCLI(t, "", "kazan", "runbook", "update", "KRBK-01", "--clear-assets"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + itemURL).Body
	if !strings.Contains(body, `"assetIds":[]`) || !strings.Contains(body, `"controlIds":["`+idKCTL7+`"]`) {
		t.Errorf("body = %s", body)
	}
}

func TestUpdateWithTheStoredLinksSendsNoPut(t *testing.T) {
	api := newRunbookAPI(t)
	api.Handle("GET "+"/kazan/compliance/controls", func(w http.ResponseWriter, r *http.Request) {
		if r.URL.RawQuery != "key=KCTL-07" {
			t.Errorf("query = %q", r.URL.RawQuery)
		}
		_, _ = io.WriteString(w, `{"data":[{"id":"`+idKCTL7+`","key":"KCTL-07","name":"Backups"}]}`)
	})
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, krbk1Body)
	out, _, err := runCLI(t, "", "kazan", "runbook", "update", "KRBK-01", "--control", "KCTL-07")
	if err != nil || !strings.HasPrefix(out, "Nothing to update:") {
		t.Fatalf("out = %q, err = %v", out, err)
	}
}

func TestUpdateAssetRefusedByTheAPINamesTheIDs(t *testing.T) {
	api := newRunbookAPI(t)
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, krbk1Body)
	api.Respond("PUT "+itemURL, http.StatusBadRequest, `{"error":{"code":"KAZ_VAL_107",`+
		`"message":"Link only active inventory assets of this organization.","errorValues":{"assetIds":["`+idKCTL12+`"]}}}`)
	_, _, err := runCLI(t, `{"assetIds":["`+idKCTL12+`"]}`, "kazan", "runbook", "update", "KRBK-01")
	if err == nil || !strings.HasPrefix(err.Error(), "not saved: no active inventory asset of this organization has the id "+idKCTL12+";") {
		t.Fatalf("err = %v", err)
	}
}

func TestUpdateLinkRefusalsBeforeAnyCall(t *testing.T) {
	tests := []struct {
		name, want string
		args       []string
	}{
		{"set and clear", "--control and --clear-controls exclude each other", []string{"--control", "KCTL-12", "--clear-controls"}},
		{"asset and clear", "--asset and --clear-assets exclude each other", []string{"--asset", "KAST-03", "--clear-assets"}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newRunbookAPI(t)
			_, _, err := runCLI(t, "", append([]string{"kazan", "runbook", "update", "KRBK-01"}, tt.args...)...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}
