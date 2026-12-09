package ticket

import (
	"net/http"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	idPlaybook3  = "f0000000-0000-4000-8000-000000000003"
	idRisk7      = "e0000000-0000-4000-8000-000000000007"
	idControl52  = "c0000000-0000-4000-8000-000000000052"
	playbooksURL = "/kazan/playbooks"
	risksURL     = "/kazan/compliance/risks"
	controlsURL  = "/kazan/compliance/controls"
)

// respondKey answers the list read of path with body, and fails the test unless the read asks for
// exactly key through the key filter, never a search.
func respondKey(t *testing.T, api *clitest.MockAPI, path, key, body string) {
	t.Helper()
	api.Handle("GET "+path, func(w http.ResponseWriter, r *http.Request) {
		q := r.URL.Query()
		if q.Get("key") != key || q.Has("search") {
			t.Errorf("%s query = %q, want key=%s", path, r.URL.RawQuery, key)
		}
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(body))
	})
}

// drillLookups serves the playbook KPBK-03, the risk KRSK-07 and the control KCTL-52.
func drillLookups(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	respondKey(t, api, playbooksURL, "KPBK-03", `{"data":[{"id":"`+idPlaybook3+`","key":"KPBK-03","number":3,"title":"Backup restore","stepCount":2}]}`)
	respondKey(t, api, risksURL, "KRSK-07", `{"data":[{"id":"`+idRisk7+`","key":"KRSK-07","number":7,"title":"Service outage"}]}`)
	respondKey(t, api, controlsURL, "KCTL-52", `{"data":[{"id":"`+idControl52+`","key":"KCTL-52","number":52,"name":"Backups restored"}]}`)
}

func TestCreateDrillResolvesEveryKeyAndSendsTheDrill(t *testing.T) {
	api := newTicketAPI(t)
	drillLookups(t, api)
	api.Respond("POST /kazan/boards/"+idOps+"/tickets", http.StatusCreated,
		`{"data":`+ticketJSON(idT43, "OPS-43", "Restore drill", idOps, "OPS")+`}`)
	out, _, err := runCLI(t, "", "kazan", "ticket", "create", "--title", "Restore drill", "--type", "drill",
		"--priority", "medium", "--status", "todo", "--mission-rank", "s", "--drill-type", "backup_restore",
		"--playbook", "kpbk-03", "--interval-months", "6", "--risk", "krsk-07", "--drill-control", "KCTL-52")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Created ticket OPS-43: Restore drill\n" {
		t.Errorf("out = %q", out)
	}
	got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")
	wantDrill := map[string]any{"type": "BACKUP_RESTORE", "playbookId": idPlaybook3, "intervalMonths": float64(6)}
	if got["type"] != "DRILL" || !reflect.DeepEqual(got["drill"], wantDrill) ||
		!reflect.DeepEqual(got["riskIds"], []any{idRisk7}) || !reflect.DeepEqual(got["controlIds"], []any{idControl52}) {
		t.Errorf("body = %v", got)
	}
}

func TestCreateOneOffDrillSendsANullInterval(t *testing.T) {
	api := newTicketAPI(t)
	drillLookups(t, api)
	api.Respond("POST /kazan/boards/"+idOps+"/tickets", http.StatusCreated,
		`{"data":`+ticketJSON(idT43, "OPS-43", "Restore drill", idOps, "OPS")+`}`)
	_, _, err := runCLI(t, "", "kazan", "ticket", "create", "--title", "Restore drill", "--type", "DRILL",
		"--priority", "MEDIUM", "--status", "TODO", "--mission-rank", "S", "--drill-type", "SECURITY_INCIDENT",
		"--playbook", idPlaybook3)
	if err != nil {
		t.Fatal(err)
	}
	body := api.Request("POST /kazan/boards/" + idOps + "/tickets").Body
	if !strings.Contains(body, `"drill":{"type":"SECURITY_INCIDENT","playbookId":"`+idPlaybook3+`","intervalMonths":null}`) ||
		strings.Contains(body, "riskIds") || strings.Contains(body, "controlIds") {
		t.Errorf("body = %s", body)
	}
	for _, call := range api.Calls() {
		if call == "GET "+playbooksURL {
			t.Errorf("a playbook id was looked up: %v", api.Calls())
		}
	}
}

func TestCreateDrillRefusalsMakeNoCall(t *testing.T) {
	base := []string{"kazan", "ticket", "create", "--title", "x", "--priority", "LOW", "--status", "TODO", "--mission-rank", "S"}
	tests := []struct {
		name string
		args []string
		want string
	}{
		{"drill without playbook", []string{"--type", "DRILL", "--drill-type", "BACKUP_RESTORE"}, "a DRILL ticket needs --drill-type and --playbook"},
		{"drill flag on a bug", []string{"--type", "BUG", "--risk", "KRSK-07"}, "apply only to --type DRILL"},
		{"unknown drill type", []string{"--type", "DRILL", "--drill-type", "FIRE", "--playbook", "KPBK-03"}, "invalid --drill-type value"},
		{"interval too long", []string{"--type", "DRILL", "--drill-type", "BACKUP_RESTORE", "--playbook", "KPBK-03",
			"--interval-months", "37"}, "--interval-months must be 1 to 36"},
		{"bare playbook number", []string{"--type", "DRILL", "--drill-type", "BACKUP_RESTORE", "--playbook", "3"}, "KPBK-03"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newTicketAPI(t)
			_, _, err := runCLI(t, "", append(append([]string(nil), base...), tt.args...)...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestCreateDrillUnknownRiskExits2AndCreatesNothing(t *testing.T) {
	api := newTicketAPI(t)
	drillLookups(t, api)
	respondKey(t, api, risksURL, "KRSK-08", `{"data":[]}`)
	_, _, err := runCLI(t, "", "kazan", "ticket", "create", "--title", "x", "--type", "DRILL", "--priority", "LOW",
		"--status", "TODO", "--mission-rank", "S", "--drill-type", "BACKUP_RESTORE", "--playbook", "KPBK-03",
		"--risk", "KRSK-08")
	if err == nil || client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "risk KRSK-08 not found") {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "POST ") {
			t.Errorf("a ticket was created: %v", api.Calls())
		}
	}
}

func TestCreateDrillUnknownPlaybookExits2(t *testing.T) {
	api := newTicketAPI(t)
	respondKey(t, api, playbooksURL, "KPBK-09", `{"data":[]}`)
	_, _, err := runCLI(t, "", "kazan", "ticket", "create", "--title", "x", "--type", "DRILL", "--priority", "LOW",
		"--status", "TODO", "--mission-rank", "S", "--drill-type", "BACKUP_RESTORE", "--playbook", "KPBK-09")
	if err == nil || client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "playbook KPBK-09 not found in this organization") {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
}

// drillDetail is OPS-42 as a DRILL ticket with a recurring drill, one risk and one control.
func drillDetail() string {
	return `{"data":` + strings.TrimSuffix(ticketJSON(idT42, "OPS-42", "Restore drill", idOps, "OPS"), "}") +
		`,"drill":{"type":"BACKUP_RESTORE","playbookId":"` + idPlaybook3 + `","playbookKey":"KPBK-03",` +
		`"playbookTitle":"Backup restore","intervalMonths":6,"previousTicketId":"p1","previousTicketKey":"OPS-41",` +
		`"nextTicketId":null,"nextTicketKey":null},` +
		`"risks":[{"id":"` + idRisk7 + `","key":"KRSK-07","title":"Service outage"}],` +
		`"controls":[{"id":"` + idControl52 + `","key":"KCTL-52","title":"Backups restored"}]}}`
}

func TestUpdateIntervalKeepsTheStoredDrillTypeAndPlaybook(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK, drillDetail())
	api.Respond("PUT /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK,
		`{"data":`+ticketJSON(idT42, "OPS-42", "Restore drill", idOps, "OPS")+`}`)
	if _, _, err := runCLI(t, "", "kazan", "ticket", "update", "OPS-42", "--interval-months", "0", "--risk", ""); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT /kazan/boards/" + idOps + "/tickets/" + idT42).Body
	want := `{"drill":{"type":"BACKUP_RESTORE","playbookId":"` + idPlaybook3 + `","intervalMonths":null},"riskIds":[]}`
	if body != want {
		t.Errorf("body = %s, want %s", body, want)
	}
}

func TestUpdateControlsAloneReadsNoDrill(t *testing.T) {
	api := newTicketAPI(t)
	drillLookups(t, api)
	api.Respond("PUT /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK,
		`{"data":`+ticketJSON(idT42, "OPS-42", "Restore drill", idOps, "OPS")+`}`)
	if _, _, err := runCLI(t, "", "kazan", "ticket", "update", "OPS-42", "--drill-control", "kctl-52,KCTL-52"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT /kazan/boards/" + idOps + "/tickets/" + idT42).Body
	if body != `{"controlIds":["`+idControl52+`"]}` {
		t.Errorf("body = %s", body)
	}
	for _, call := range api.Calls() {
		if call == "GET /kazan/boards/"+idOps+"/tickets/"+idT42 {
			t.Errorf("the ticket detail was read: %v", api.Calls())
		}
	}
}

func TestUpdateDrillOnATicketWithoutOneNeedsTypeAndPlaybook(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK,
		`{"data":`+ticketJSON(idT42, "OPS-42", "Login crash", idOps, "OPS")+`}`)
	_, _, err := runCLI(t, "", "kazan", "ticket", "update", "OPS-42", "--type", "DRILL", "--drill-type", "BACKUP_RESTORE")
	if err == nil || err.Error() != "ticket OPS-42 has no drill yet: give --drill-type and --playbook" {
		t.Fatalf("err = %v", err)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "PUT ") {
			t.Errorf("the ticket was updated: %v", api.Calls())
		}
	}
}

func TestGetPrintsTheDrill(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK, drillDetail())
	out, _, err := runCLI(t, "", "kazan", "ticket", "get", "OPS-42")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{
		"Drill Type: BACKUP_RESTORE\n",
		"Playbook: KPBK-03 Backup restore\n",
		"Interval: every 6 months\n",
		"Previous Drill: OPS-41\n",
		"Risks:    KRSK-07 Service outage\n",
		"Controls: KCTL-52 Backups restored\n",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("out lacks %q:\n%s", want, out)
		}
	}
	if strings.Contains(out, "Next Drill:") {
		t.Errorf("out = %s", out)
	}
}
