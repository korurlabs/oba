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
	idRunbook3  = "f0000000-0000-4000-8000-000000000003"
	idRunbook4  = "f0000000-0000-4000-8000-000000000004"
	idControl52 = "c0000000-0000-4000-8000-000000000052"
	runbooksURL = "/kazan/runbooks"
	controlsURL = "/kazan/compliance/controls"
)

// chaosArgs are the five experiment flags of a chaos experiment, each with a value.
var chaosArgs = []string{
	"--hypothesis", " Writes resume within 60 seconds ", "--chaos-scope", "Staging database cluster",
	"--allowed-faults", "Stop the primary node", "--abort-conditions", "Errors above 5% for 2 minutes",
	"--rollback", "Start the primary node again",
}

// chaosBody is the five experiment fields as the request sends them for chaosArgs, trimmed.
var chaosBody = map[string]any{
	"hypothesis": "Writes resume within 60 seconds", "scope": "Staging database cluster",
	"allowedFaults": "Stop the primary node", "abortConditions": "Errors above 5% for 2 minutes",
	"rollback": "Start the primary node again",
}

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

// runbookLookup serves the runbook KRBK-03.
func runbookLookup(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	respondKey(t, api, runbooksURL, "KRBK-03", `{"data":[{"id":"`+idRunbook3+`","key":"KRBK-03","number":3,"title":"Backup restore","stepCount":2}]}`)
}

// drillCreate runs ticket create of a DRILL ticket with the given drill flags.
func drillCreate(t *testing.T, drill ...string) (string, error) {
	t.Helper()
	args := []string{"kazan", "ticket", "create", "--title", "Restore drill", "--type", "DRILL", "--priority", "MEDIUM",
		"--status", "TODO", "--mission-rank", "S"}
	out, _, err := runCLI(t, "", append(args, drill...)...)
	return out, err
}

// respondCreated answers the create of a ticket on OPS with OPS-43.
func respondCreated(api *clitest.MockAPI) {
	api.Respond("POST /kazan/boards/"+idOps+"/tickets", http.StatusCreated,
		`{"data":`+ticketJSON(idT43, "OPS-43", "Restore drill", idOps, "OPS")+`}`)
}

// noWrite fails the test when the run sent a create or an update.
func noWrite(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "POST ") || strings.HasPrefix(call, "PUT ") {
			t.Errorf("a ticket was written: %v", api.Calls())
		}
	}
}

func TestCreateProcedureTestResolvesTheRunbookAndSendsTheDrill(t *testing.T) {
	api := newTicketAPI(t)
	runbookLookup(t, api)
	respondKey(t, api, controlsURL, "KCTL-52", `{"data":[{"id":"`+idControl52+`","key":"KCTL-52","number":52,"name":"Backups restored"}]}`)
	respondCreated(api)
	out, err := drillCreate(t, "--drill-type", "procedure_test", "--runbook", "krbk-03", "--interval-months", "6",
		"--control", "KCTL-52")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Created ticket OPS-43: Restore drill\n" {
		t.Errorf("out = %q", out)
	}
	got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")
	wantDrill := map[string]any{"type": "PROCEDURE_TEST", "runbookId": idRunbook3, "intervalMonths": float64(6)}
	if got["type"] != "DRILL" || !reflect.DeepEqual(got["drill"], wantDrill) || got["controlId"] != idControl52 {
		t.Errorf("body = %v", got)
	}
	for _, removed := range []string{"riskIds", "controlIds"} {
		if _, ok := got[removed]; ok {
			t.Errorf("body sends %s: %v", removed, got)
		}
	}
}

func TestCreateChaosExperimentSendsTheFiveFieldsAndNoRunbook(t *testing.T) {
	api := newTicketAPI(t)
	respondCreated(api)
	if _, err := drillCreate(t, append([]string{"--drill-type", "CHAOS_EXPERIMENT"}, chaosArgs...)...); err != nil {
		t.Fatal(err)
	}
	got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")
	want := map[string]any{"type": "CHAOS_EXPERIMENT", "intervalMonths": nil}
	for k, v := range chaosBody {
		want[k] = v
	}
	if !reflect.DeepEqual(got["drill"], want) {
		t.Errorf("drill = %v\nwant    %v", got["drill"], want)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "GET "+runbooksURL) {
			t.Errorf("a runbook was looked up: %v", api.Calls())
		}
	}
}

func TestCreateDrillRefusalsMakeNoCall(t *testing.T) {
	chaosWithout := func(flag string) []string {
		args := []string{"--drill-type", "CHAOS_EXPERIMENT"}
		for i := 0; i < len(chaosArgs); i += 2 {
			if chaosArgs[i] != flag {
				args = append(args, chaosArgs[i], chaosArgs[i+1])
			}
		}
		return args
	}
	tests := []struct {
		name string
		args []string
		want string
	}{
		{"drill without type", []string{"--runbook", "KRBK-03"},
			"a DRILL ticket needs --drill-type: PROCEDURE_TEST, RESPONSE_EXERCISE or CHAOS_EXPERIMENT"},
		{"procedure test without runbook", []string{"--drill-type", "PROCEDURE_TEST"}, "a PROCEDURE_TEST drill needs --runbook"},
		{"runbook on a chaos experiment", append([]string{"--drill-type", "CHAOS_EXPERIMENT", "--runbook", "KRBK-03"}, chaosArgs...),
			"--runbook applies only to a PROCEDURE_TEST drill"},
		{"chaos without hypothesis", chaosWithout("--hypothesis"), "a CHAOS_EXPERIMENT drill needs --hypothesis (a blank"},
		{"chaos without scope", chaosWithout("--chaos-scope"), "a CHAOS_EXPERIMENT drill needs --chaos-scope (a blank"},
		{"chaos without allowed faults", chaosWithout("--allowed-faults"), "needs --allowed-faults (a blank"},
		{"chaos without abort conditions", chaosWithout("--abort-conditions"), "needs --abort-conditions (a blank"},
		{"chaos without rollback", chaosWithout("--rollback"), "needs --rollback (a blank"},
		{"chaos with no field", []string{"--drill-type", "CHAOS_EXPERIMENT"},
			"needs --hypothesis, --chaos-scope, --allowed-faults, --abort-conditions and --rollback"},
		{"chaos with a blank field", append(chaosWithout("--rollback"), "--rollback", "  "), "needs --rollback (a blank"},
		{"chaos flags on a procedure test", []string{"--drill-type", "PROCEDURE_TEST", "--runbook", "KRBK-03",
			"--hypothesis", "x", "--rollback", "y"}, "--hypothesis and --rollback apply only to a CHAOS_EXPERIMENT drill"},
		{"old drill type", []string{"--drill-type", "BACKUP_RESTORE", "--runbook", "KRBK-03"}, "invalid --drill-type value"},
		{"playbook on a procedure test", []string{"--drill-type", "PROCEDURE_TEST", "--runbook", "KRBK-03", "--playbook", "KPBK-01"},
			"--playbook does not apply to a PROCEDURE_TEST drill"},
		{"response exercise without playbook", []string{"--drill-type", "RESPONSE_EXERCISE"},
			"a RESPONSE_EXERCISE drill needs --playbook"},
		{"runbook on a response exercise", []string{"--drill-type", "response_exercise", "--playbook", "KPBK-01", "--runbook", "KRBK-03"},
			"--runbook applies only to a PROCEDURE_TEST drill"},
		{"chaos flag on a response exercise", []string{"--drill-type", "RESPONSE_EXERCISE", "--playbook", "KPBK-01", "--rollback", "r"},
			"--rollback applies only to a CHAOS_EXPERIMENT drill"},
		{"bare playbook number", []string{"--drill-type", "RESPONSE_EXERCISE", "--playbook", "1"}, "KPBK-01"},
		{"old risk flag", []string{"--drill-type", "PROCEDURE_TEST", "--runbook", "KRBK-03", "--risk", "KRSK-07"}, "unknown flag: --risk"},
		{"old drill control flag", []string{"--drill-type", "PROCEDURE_TEST", "--runbook", "KRBK-03", "--drill-control", "KCTL-52"},
			"unknown flag: --drill-control"},
		{"interval too long", []string{"--drill-type", "PROCEDURE_TEST", "--runbook", "KRBK-03", "--interval-months", "37"},
			"--interval-months must be 1 to 36"},
		{"bare runbook number", []string{"--drill-type", "PROCEDURE_TEST", "--runbook", "3"}, "KRBK-03"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newTicketAPI(t)
			_, err := drillCreate(t, tt.args...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestCreateDrillFlagsOnAnotherTypeMakeNoCall(t *testing.T) {
	api := newTicketAPI(t)
	_, _, err := runCLI(t, "", "kazan", "ticket", "create", "--title", "x", "--type", "BUG", "--priority", "LOW",
		"--status", "TODO", "--mission-rank", "S", "--hypothesis", "x")
	if err == nil || !strings.Contains(err.Error(), "apply only to --type DRILL") {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestCreateDrillUnknownRunbookExits2(t *testing.T) {
	api := newTicketAPI(t)
	respondKey(t, api, runbooksURL, "KRBK-09", `{"data":[]}`)
	_, err := drillCreate(t, "--drill-type", "PROCEDURE_TEST", "--runbook", "KRBK-09")
	if err == nil || client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "runbook KRBK-09 not found in this organization") {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
	noWrite(t, api)
}

// procedureDetail is OPS-42 as a procedure test of KRBK-03, every 6 months.
func procedureDetail() string {
	return `{"data":` + strings.TrimSuffix(ticketJSON(idT42, "OPS-42", "Restore drill", idOps, "OPS"), "}") +
		`,"drill":{"type":"PROCEDURE_TEST","runbookId":"` + idRunbook3 + `","runbookKey":"KRBK-03",` +
		`"runbookTitle":"Backup restore","intervalMonths":6,"previousTicketId":"p1","previousTicketKey":"OPS-41",` +
		`"nextTicketId":null,"nextTicketKey":null,"hypothesis":null,"scope":null,"allowedFaults":null,` +
		`"abortConditions":null,"rollback":null}}}`
}

// chaosDetail is OPS-42 as a one-off chaos experiment with its five fields.
func chaosDetail() string {
	return `{"data":` + strings.TrimSuffix(ticketJSON(idT42, "OPS-42", "Failover drill", idOps, "OPS"), "}") +
		`,"drill":{"type":"CHAOS_EXPERIMENT","runbookId":null,"runbookKey":null,"runbookTitle":null,` +
		`"intervalMonths":null,"previousTicketId":null,"previousTicketKey":null,"nextTicketId":null,"nextTicketKey":null,` +
		`"hypothesis":"Writes resume within 60 seconds","scope":"Staging database cluster",` +
		`"allowedFaults":"Stop the primary node","abortConditions":"Errors above 5% for 2 minutes",` +
		`"rollback":"Start the primary node again\nand check replication"}}}`
}

// updateDrillAPI serves OPS-42 with detail and answers its update.
func updateDrillAPI(t *testing.T, detail string) *clitest.MockAPI {
	t.Helper()
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK, detail)
	api.Respond("PUT /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK,
		`{"data":`+ticketJSON(idT42, "OPS-42", "Restore drill", idOps, "OPS")+`}`)
	return api
}

// updatedDrill returns the drill the update of OPS-42 sent.
func updatedDrill(t *testing.T, api *clitest.MockAPI) any {
	t.Helper()
	return bodyOf(t, api, "PUT /kazan/boards/"+idOps+"/tickets/"+idT42)["drill"]
}

func TestUpdateIntervalKeepsTheStoredRunbook(t *testing.T) {
	api := updateDrillAPI(t, procedureDetail())
	if _, _, err := runCLI(t, "", "kazan", "ticket", "update", "OPS-42", "--interval-months", "0"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT /kazan/boards/" + idOps + "/tickets/" + idT42).Body
	want := `{"drill":{"type":"PROCEDURE_TEST","runbookId":"` + idRunbook3 + `","intervalMonths":null}}`
	if body != want {
		t.Errorf("body = %s, want %s", body, want)
	}
}

func TestUpdateKeepsTheStoredExperimentFields(t *testing.T) {
	api := updateDrillAPI(t, chaosDetail())
	if _, _, err := runCLI(t, "", "kazan", "ticket", "update", "OPS-42", "--interval-months", "3",
		"--hypothesis", "Writes resume within 30 seconds"); err != nil {
		t.Fatal(err)
	}
	want := map[string]any{
		"type": "CHAOS_EXPERIMENT", "intervalMonths": float64(3), "hypothesis": "Writes resume within 30 seconds",
		"scope": "Staging database cluster", "allowedFaults": "Stop the primary node",
		"abortConditions": "Errors above 5% for 2 minutes", "rollback": "Start the primary node again\nand check replication",
	}
	if got := updatedDrill(t, api); !reflect.DeepEqual(got, want) {
		t.Errorf("drill = %v\nwant    %v", got, want)
	}
}

func TestUpdateMoveOffChaosDropsTheExperimentFields(t *testing.T) {
	api := updateDrillAPI(t, chaosDetail())
	runbookLookup(t, api)
	if _, _, err := runCLI(t, "", "kazan", "ticket", "update", "OPS-42", "--drill-type", "PROCEDURE_TEST",
		"--runbook", "KRBK-03"); err != nil {
		t.Fatal(err)
	}
	want := map[string]any{"type": "PROCEDURE_TEST", "runbookId": idRunbook3, "intervalMonths": nil}
	if got := updatedDrill(t, api); !reflect.DeepEqual(got, want) {
		t.Errorf("drill = %v\nwant    %v", got, want)
	}
}

func TestUpdateMoveToChaosDropsTheRunbook(t *testing.T) {
	api := updateDrillAPI(t, procedureDetail())
	args := append([]string{"kazan", "ticket", "update", "OPS-42", "--drill-type", "CHAOS_EXPERIMENT"}, chaosArgs...)
	if _, _, err := runCLI(t, "", args...); err != nil {
		t.Fatal(err)
	}
	want := map[string]any{"type": "CHAOS_EXPERIMENT", "intervalMonths": float64(6)}
	for k, v := range chaosBody {
		want[k] = v
	}
	if got := updatedDrill(t, api); !reflect.DeepEqual(got, want) {
		t.Errorf("drill = %v\nwant    %v", got, want)
	}
}

func TestUpdateDrillRefusalsSendNoUpdate(t *testing.T) {
	tests := []struct {
		name   string
		detail string
		args   []string
		want   string
	}{
		{"move to procedure test without runbook", chaosDetail(), []string{"--drill-type", "PROCEDURE_TEST"},
			"a PROCEDURE_TEST drill needs --runbook, the runbook whose steps it tests: ticket OPS-42 has none"},
		{"move to chaos without fields", procedureDetail(), []string{"--drill-type", "CHAOS_EXPERIMENT"},
			"needs --hypothesis, --chaos-scope, --allowed-faults, --abort-conditions and --rollback"},
		{"move to chaos missing one field", procedureDetail(),
			[]string{"--drill-type", "CHAOS_EXPERIMENT", "--hypothesis", "h", "--chaos-scope", "s", "--allowed-faults", "f",
				"--abort-conditions", "a"}, "a CHAOS_EXPERIMENT drill needs --rollback (a blank"},
		{"experiment field on a stored procedure test", procedureDetail(), []string{"--hypothesis", "h"},
			"--hypothesis applies only to a CHAOS_EXPERIMENT drill"},
		{"runbook on a stored chaos experiment", chaosDetail(), []string{"--runbook", idRunbook4},
			"--runbook applies only to a PROCEDURE_TEST drill"},
		{"no drill yet", `{"data":` + ticketJSON(idT42, "OPS-42", "Login crash", idOps, "OPS") + `}`,
			[]string{"--interval-months", "6"}, "ticket OPS-42 has no drill yet: give --drill-type and the flags of that type"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := updateDrillAPI(t, tt.detail)
			_, _, err := runCLI(t, "", append([]string{"kazan", "ticket", "update", "OPS-42"}, tt.args...)...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			noWrite(t, api)
		})
	}
}

func TestUpdateDrillRefusalsBeforeAnyCall(t *testing.T) {
	tests := []struct {
		name string
		args []string
		want string
	}{
		{"runbook with experiment flag", []string{"--runbook", "KRBK-03", "--rollback", "r"},
			"--runbook and --rollback cannot be used together"},
		{"blank experiment field", []string{"--hypothesis", " "}, "needs --hypothesis (a blank"},
		{"chaos flag with procedure test", []string{"--drill-type", "PROCEDURE_TEST", "--chaos-scope", "s"},
			"--chaos-scope applies only to a CHAOS_EXPERIMENT drill"},
		{"runbook with chaos", []string{"--drill-type", "CHAOS_EXPERIMENT", "--runbook", "KRBK-03"},
			"--runbook applies only to a PROCEDURE_TEST drill"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newTicketAPI(t)
			_, _, err := runCLI(t, "", append([]string{"kazan", "ticket", "update", "OPS-42"}, tt.args...)...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestGetPrintsAProcedureTest(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK, procedureDetail())
	out, _, err := runCLI(t, "", "kazan", "ticket", "get", "OPS-42")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{
		"Drill Type: PROCEDURE_TEST\n",
		"Runbook: KRBK-03 Backup restore\n",
		"Interval: every 6 months\n",
		"Previous Drill: OPS-41\n",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("out lacks %q:\n%s", want, out)
		}
	}
	for _, absent := range []string{"Next Drill:", "Hypothesis:", "Rollback:", "Risks:", "Controls:"} {
		if strings.Contains(out, absent) {
			t.Errorf("out has %q:\n%s", absent, out)
		}
	}
}

func TestGetPrintsTheFiveExperimentFields(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK, chaosDetail())
	out, _, err := runCLI(t, "", "kazan", "ticket", "get", "OPS-42")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{
		"Drill Type: CHAOS_EXPERIMENT\n",
		"Interval: one-off\n",
		"Hypothesis: Writes resume within 60 seconds\n",
		"Scope: Staging database cluster\n",
		"Allowed Faults: Stop the primary node\n",
		"Abort Conditions: Errors above 5% for 2 minutes\n",
		"Rollback: Start the primary node again\nand check replication\n",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("out lacks %q:\n%s", want, out)
		}
	}
	if strings.Contains(out, "Runbook:") {
		t.Errorf("out = %s", out)
	}
}
