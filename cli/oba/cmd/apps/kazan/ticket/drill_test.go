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

// chaosBody is the five experiment fields of a chaos experiment as the request sends them.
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

// drillObject is the JSON object of a DRILL create whose drill is drill, a JSON value.
func drillObject(drill string) string {
	return `{"title":"Restore drill","type":"DRILL","priority":"MEDIUM","status":"TODO","missionRank":"S","drill":` + drill + `}`
}

// drillCreate runs ticket create of a DRILL ticket with drill and the given flags.
func drillCreate(t *testing.T, drill string, flags ...string) (string, error) {
	t.Helper()
	out, _, err := createTicket(t, drillObject(drill), flags...)
	return out, err
}

// chaosKeys are the keys of chaosBody in the API's request order.
var chaosKeys = []string{"hypothesis", "scope", "allowedFaults", "abortConditions", "rollback"}

// chaosDrill is a chaos experiment with every field of chaosBody but omit, and extra, which starts
// with a comma, appended.
func chaosDrill(omit, extra string) string {
	parts := []string{`"type":"CHAOS_EXPERIMENT"`}
	for _, key := range chaosKeys {
		if key != omit {
			parts = append(parts, `"`+key+`":"`+chaosBody[key].(string)+`"`)
		}
	}
	return "{" + strings.Join(parts, ",") + extra + "}"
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
	out, err := drillCreate(t, `{"type":"PROCEDURE_TEST","intervalMonths":6}`, "--runbook", "krbk-03", "--control", "KCTL-52")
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

func TestCreateProcedureTestSendsTheRunbookIDOfTheObject(t *testing.T) {
	api := newTicketAPI(t)
	respondCreated(api)
	if _, err := drillCreate(t, `{"type":"PROCEDURE_TEST","runbookId":"`+idRunbook4+`"}`); err != nil {
		t.Fatal(err)
	}
	want := map[string]any{"type": "PROCEDURE_TEST", "runbookId": idRunbook4}
	if got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")["drill"]; !reflect.DeepEqual(got, want) {
		t.Errorf("drill = %v\nwant    %v", got, want)
	}
	if calls := api.Calls(); len(calls) != 2 || calls[0] != "GET /kazan/boards/"+idOps+"/backlog" {
		t.Errorf("calls = %v, want the backlog read and the create", calls)
	}
}

func TestCreateChaosExperimentSendsTheFiveFieldsAndNoRunbook(t *testing.T) {
	api := newTicketAPI(t)
	respondCreated(api)
	if _, err := drillCreate(t, chaosDrill("", "")); err != nil {
		t.Fatal(err)
	}
	got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")
	want := map[string]any{"type": "CHAOS_EXPERIMENT"}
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
	type refusal struct {
		name, drill string
		flags       []string
		want        string
	}
	tests := []refusal{
		{"drill without type", `{"intervalMonths":6}`, []string{"--runbook", "KRBK-03"},
			`a DRILL ticket needs "drill" with its "type": PROCEDURE_TEST, RESPONSE_EXERCISE or CHAOS_EXPERIMENT`},
		{"drill ticket without drill", `null`, nil, `a DRILL ticket needs "drill" with its "type"`},
		{"procedure test without runbook", `{"type":"PROCEDURE_TEST"}`, nil,
			"a PROCEDURE_TEST drill needs drill.runbookId or --runbook"},
		{"runbook flag on a chaos experiment", chaosDrill("", ""), []string{"--runbook", "KRBK-03"},
			"drill.runbookId and --runbook apply only to a PROCEDURE_TEST drill"},
		{"runbook key on a chaos experiment", chaosDrill("", `,"runbookId":"`+idRunbook3+`"`), nil,
			"drill.runbookId and --runbook apply only to a PROCEDURE_TEST drill"},
		{"chaos with no field", `{"type":"CHAOS_EXPERIMENT"}`, nil,
			"needs drill.hypothesis, drill.scope, drill.allowedFaults, drill.abortConditions and drill.rollback (a blank"},
		{"chaos with a blank field", chaosDrill("rollback", `,"rollback":"  "`), nil, "needs drill.rollback (a blank"},
		{"chaos fields on a procedure test", `{"type":"PROCEDURE_TEST","hypothesis":"x","rollback":"y"}`,
			[]string{"--runbook", "KRBK-03"}, "drill.hypothesis and drill.rollback apply only to a CHAOS_EXPERIMENT drill"},
		{"old drill type", `{"type":"BACKUP_RESTORE"}`, nil, `invalid "drill.type" value "BACKUP_RESTORE"`},
		{"drill type not in the API's spelling", `{"type":"procedure_test"}`, []string{"--runbook", "KRBK-03"},
			`invalid "drill.type" value "procedure_test": allowed values are PROCEDURE_TEST, RESPONSE_EXERCISE, CHAOS_EXPERIMENT`},
		{"playbook on a procedure test", `{"type":"PROCEDURE_TEST"}`, []string{"--runbook", "KRBK-03", "--playbook", "KPBK-01"},
			"drill.playbookId and --playbook do not apply to a PROCEDURE_TEST drill"},
		{"response exercise without playbook", `{"type":"RESPONSE_EXERCISE"}`, nil,
			"a RESPONSE_EXERCISE drill needs drill.playbookId or --playbook"},
		{"runbook on a response exercise", `{"type":"RESPONSE_EXERCISE","playbookId":"` + idPlaybook1 + `"}`,
			[]string{"--runbook", "KRBK-03"}, "drill.runbookId and --runbook apply only to a PROCEDURE_TEST drill"},
		{"chaos key on a response exercise", `{"type":"RESPONSE_EXERCISE","rollback":"r"}`, []string{"--playbook", "KPBK-01"},
			"drill.rollback applies only to a CHAOS_EXPERIMENT drill"},
		{"bare playbook number", `{"type":"RESPONSE_EXERCISE"}`, []string{"--playbook", "1"}, "KPBK-01"},
		{"bare runbook number", `{"type":"PROCEDURE_TEST"}`, []string{"--runbook", "3"}, "KRBK-03"},
		{"interval too long", `{"type":"PROCEDURE_TEST","intervalMonths":37}`, []string{"--runbook", "KRBK-03"},
			"drill.intervalMonths must be 1 to 36, or null for a one-off drill, got 37"},
		{"interval zero", `{"type":"PROCEDURE_TEST","intervalMonths":0}`, []string{"--runbook", "KRBK-03"},
			"drill.intervalMonths must be 1 to 36, or null for a one-off drill, got 0"},
		{"interval as text", `{"type":"PROCEDURE_TEST","intervalMonths":"6"}`, []string{"--runbook", "KRBK-03"},
			`"drill.intervalMonths" holds a JSON string; give a int`},
		{"unknown drill key", `{"type":"PROCEDURE_TEST","hypotesis":"x"}`, []string{"--runbook", "KRBK-03"},
			`drill: unknown field "hypotesis". Did you mean "hypothesis"?`},
		{"outcome not in the API's spelling", `{"type":"PROCEDURE_TEST","outcome":"passed"}`, []string{"--runbook", "KRBK-03"},
			`invalid "drill.outcome" value "passed": allowed values are PASSED, PARTIALLY_PASSED, FAILED`},
		{"empty runbook flag", `{"type":"PROCEDURE_TEST"}`, []string{"--runbook", ""},
			`--runbook is empty; give a value, or clear the runbook with "drill.runbookId": null`},
	}
	for _, key := range chaosKeys {
		tests = append(tests, refusal{"chaos without " + key, chaosDrill(key, ""), nil,
			"a CHAOS_EXPERIMENT drill needs drill." + key + " (a blank"})
	}
	for _, flag := range []string{"--drill-type", "--interval-months", "--hypothesis", "--chaos-scope", "--allowed-faults",
		"--abort-conditions", "--rollback", "--risk", "--drill-control"} {
		tests = append(tests, refusal{"removed flag " + flag, `{"type":"PROCEDURE_TEST"}`, []string{flag, "x"},
			"unknown flag: " + flag})
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newTicketAPI(t)
			_, err := drillCreate(t, tt.drill, tt.flags...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestCreateDrillOnAnotherTypeMakesNoCall(t *testing.T) {
	for name, run := range map[string]struct {
		object string
		flags  []string
	}{
		"drill key": {newTicket("x", `,"drill":{"type":"PROCEDURE_TEST","runbookId":"`+idRunbook3+`"}`), nil},
		"runbook":   {newTicket("x", ""), []string{"--runbook", "KRBK-03"}},
	} {
		t.Run(name, func(t *testing.T) {
			api := newTicketAPI(t)
			_, _, err := createTicket(t, run.object, run.flags...)
			if err == nil || err.Error() != `"drill" and --runbook apply only to "type": "DRILL"` {
				t.Fatalf("err = %v", err)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestCreateDrillUnknownRunbookExits2(t *testing.T) {
	api := newTicketAPI(t)
	respondKey(t, api, runbooksURL, "KRBK-09", `{"data":[]}`)
	_, err := drillCreate(t, `{"type":"PROCEDURE_TEST"}`, "--runbook", "KRBK-09")
	if err == nil || client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "runbook KRBK-09 not found in this organization") {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
	noWrite(t, api)
}

// outcomeKeys are the keys a drill of any type is read with, none of them set.
const outcomeKeys = `,"scenario":null,"successCriteria":null,"outcome":null`

// procedureDetail is OPS-42 as a procedure test of KRBK-03, every 6 months.
func procedureDetail() string {
	return `{"data":` + strings.TrimSuffix(ofType("DRILL", "Restore drill"), "}") +
		`,"drill":{"type":"PROCEDURE_TEST","runbookId":"` + idRunbook3 + `","runbookKey":"KRBK-03",` +
		`"runbookTitle":"Backup restore","playbookId":null,"intervalMonths":6,"previousTicketId":"p1",` +
		`"previousTicketKey":"OPS-41","nextTicketId":null,"nextTicketKey":null,"hypothesis":null,"scope":null,` +
		`"allowedFaults":null,"abortConditions":null,"rollback":null` + outcomeKeys + `}}}`
}

// chaosDetail is OPS-42 as a one-off chaos experiment with its five fields.
func chaosDetail() string {
	return `{"data":` + strings.TrimSuffix(ofType("DRILL", "Failover drill"), "}") +
		`,"drill":{"type":"CHAOS_EXPERIMENT","runbookId":null,"runbookKey":null,"runbookTitle":null,"playbookId":null,` +
		`"intervalMonths":null,"previousTicketId":null,"previousTicketKey":null,"nextTicketId":null,"nextTicketKey":null,` +
		`"hypothesis":"Writes resume within 60 seconds","scope":"Staging database cluster",` +
		`"allowedFaults":"Stop the primary node","abortConditions":"Errors above 5% for 2 minutes",` +
		`"rollback":"Start the primary node again\nand check replication"` + outcomeKeys + `}}}`
}

// updateDrillAPI serves OPS-42 with detail, completed by detailFields, and answers its update.
func updateDrillAPI(t *testing.T, detail string) *clitest.MockAPI {
	t.Helper()
	api := newTicketAPI(t)
	serveDetail(api, detail)
	api.Respond("PUT /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK,
		`{"data":`+ticketJSON(idT42, "OPS-42", "Restore drill", idOps, "OPS")+`}`)
	return api
}

// serveDetail answers the read of OPS-42 with detail, completed by detailFields.
func serveDetail(api *clitest.MockAPI, detail string) {
	api.Respond("GET "+ticketURL, http.StatusOK, strings.Replace(detail, `{"data":{`, `{"data":{`+detailFields+`,`, 1))
}

// updatedDrill returns the drill the update of OPS-42 sent.
func updatedDrill(t *testing.T, api *clitest.MockAPI) any {
	t.Helper()
	return sentBody(t, api)["drill"]
}

// procedureDrill is the drill of procedureDetail as an update sends it, with the given keys laid
// over it.
func procedureDrill(over map[string]any) map[string]any {
	drill := map[string]any{"type": "PROCEDURE_TEST", "runbookId": idRunbook3, "playbookId": nil, "intervalMonths": float64(6),
		"hypothesis": nil, "scope": nil, "allowedFaults": nil, "abortConditions": nil, "rollback": nil,
		"scenario": nil, "successCriteria": nil, "outcome": nil}
	for k, v := range over {
		drill[k] = v
	}
	return drill
}

func TestUpdateIntervalKeepsTheStoredRunbook(t *testing.T) {
	api := updateDrillAPI(t, procedureDetail())
	if _, _, err := updateTicket(t, `{"drill": {"intervalMonths": null}}`); err != nil {
		t.Fatal(err)
	}
	if got, want := updatedDrill(t, api), procedureDrill(map[string]any{"intervalMonths": nil}); !reflect.DeepEqual(got, want) {
		t.Errorf("drill = %v\nwant    %v", got, want)
	}
}

func TestUpdateOutcomeKeepsTheStoredScenario(t *testing.T) {
	api := updateDrillAPI(t, strings.Replace(procedureDetail(), outcomeKeys,
		`,"scenario":"Server deleted","successCriteria":"All rows are back","outcome":null`, 1))
	if _, _, err := updateTicket(t, `{"drill": {"outcome": "PARTIALLY_PASSED"}}`); err != nil {
		t.Fatal(err)
	}
	want := procedureDrill(map[string]any{"scenario": "Server deleted", "successCriteria": "All rows are back",
		"outcome": "PARTIALLY_PASSED"})
	if got := updatedDrill(t, api); !reflect.DeepEqual(got, want) {
		t.Errorf("drill = %v\nwant    %v", got, want)
	}
}

func TestUpdateKeepsTheStoredExperimentFields(t *testing.T) {
	api := updateDrillAPI(t, chaosDetail())
	if _, _, err := updateTicket(t, `{"drill": {"intervalMonths": 3, "hypothesis": "Writes resume within 30 seconds"}}`); err != nil {
		t.Fatal(err)
	}
	want := map[string]any{
		"type": "CHAOS_EXPERIMENT", "runbookId": nil, "playbookId": nil, "intervalMonths": float64(3),
		"hypothesis": "Writes resume within 30 seconds", "scope": "Staging database cluster", "allowedFaults": "Stop the primary node",
		"abortConditions": "Errors above 5% for 2 minutes", "rollback": "Start the primary node again\nand check replication",
		"scenario": nil, "successCriteria": nil, "outcome": nil,
	}
	if got := updatedDrill(t, api); !reflect.DeepEqual(got, want) {
		t.Errorf("drill = %v\nwant    %v", got, want)
	}
}

func TestUpdateMoveOffChaosDropsTheExperimentFields(t *testing.T) {
	api := updateDrillAPI(t, chaosDetail())
	runbookLookup(t, api)
	if _, _, err := updateTicket(t, `{"drill": {"type": "PROCEDURE_TEST"}}`, "--runbook", "KRBK-03"); err != nil {
		t.Fatal(err)
	}
	if got, want := updatedDrill(t, api), procedureDrill(map[string]any{"intervalMonths": nil}); !reflect.DeepEqual(got, want) {
		t.Errorf("drill = %v\nwant    %v", got, want)
	}
}

func TestUpdateMoveToChaosDropsTheRunbook(t *testing.T) {
	api := updateDrillAPI(t, procedureDetail())
	if _, _, err := updateTicket(t, `{"drill": `+chaosDrill("", "")+`}`); err != nil {
		t.Fatal(err)
	}
	want := procedureDrill(chaosBody)
	want["type"], want["runbookId"] = "CHAOS_EXPERIMENT", nil
	if got := updatedDrill(t, api); !reflect.DeepEqual(got, want) {
		t.Errorf("drill = %v\nwant    %v", got, want)
	}
}

func TestUpdateDrillRefusalsSendNoUpdate(t *testing.T) {
	tests := []struct {
		name   string
		detail string
		object string
		flags  []string
		want   string
	}{
		{"move to procedure test without runbook", chaosDetail(), `{"drill": {"type": "PROCEDURE_TEST"}}`, nil,
			"a PROCEDURE_TEST drill needs drill.runbookId or --runbook, the runbook whose steps it tests"},
		{"move to chaos without fields", procedureDetail(), `{"drill": {"type": "CHAOS_EXPERIMENT"}}`, nil,
			"needs drill.hypothesis, drill.scope, drill.allowedFaults, drill.abortConditions and drill.rollback"},
		{"move to chaos missing one field", procedureDetail(), `{"drill": ` + chaosDrill("rollback", "") + `}`, nil,
			"a CHAOS_EXPERIMENT drill needs drill.rollback (a blank"},
		{"blank experiment field", chaosDetail(), `{"drill": {"hypothesis": " "}}`, nil, "needs drill.hypothesis (a blank"},
		{"experiment field on a stored procedure test", procedureDetail(), `{"drill": {"hypothesis": "h"}}`, nil,
			"drill.hypothesis applies only to a CHAOS_EXPERIMENT drill"},
		{"runbook on a stored chaos experiment", chaosDetail(), `{}`, []string{"--runbook", idRunbook4},
			"drill.runbookId and --runbook apply only to a PROCEDURE_TEST drill"},
		{"interval out of range", procedureDetail(), `{"drill": {"intervalMonths": 37}}`, nil,
			"drill.intervalMonths must be 1 to 36, or null for a one-off drill, got 37"},
		{"drill on another type", plainDetail(""), `{"drill": {"intervalMonths": 6}}`, nil,
			`"drill" and --runbook apply only to "type": "DRILL"`},
		{"drill dropped from a drill ticket", procedureDetail(), `{"drill": null}`, nil, `a DRILL ticket needs "drill" with its "type"`},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := updateDrillAPI(t, tt.detail)
			_, _, err := updateTicket(t, tt.object, tt.flags...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			noWrite(t, api)
		})
	}
}

func TestUpdateDrillRefusalsBeforeAnyCall(t *testing.T) {
	tests := []struct {
		name   string
		object string
		flags  []string
		want   string
	}{
		{"unknown drill key", `{"drill": {"hypothesys": "h"}}`, nil, "drill: "},
		{"runbook beside its key", `{"drill": {"runbookId": "` + idRunbook3 + `"}}`, []string{"--runbook", "KRBK-03"},
			"give the runbook either as --runbook or as drill.runbookId, not both"},
		{"bare runbook number", `{}`, []string{"--runbook", "3"}, "KRBK-03"},
		{"wrong JSON type", `{"drill": {"intervalMonths": "six"}}`, nil, `"drill.intervalMonths" holds a JSON string`},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newTicketAPI(t)
			_, _, err := updateTicket(t, tt.object, tt.flags...)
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
		"Outcome: not recorded\n",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("out lacks %q:\n%s", want, out)
		}
	}
	for _, absent := range []string{"Next Drill:", "Scenario:", "Hypothesis:", "Rollback:", "Risks:", "Controls:"} {
		if strings.Contains(out, absent) {
			t.Errorf("out has %q:\n%s", absent, out)
		}
	}
}

func TestGetPrintsTheScenarioSuccessCriteriaAndOutcome(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK, strings.Replace(procedureDetail(), outcomeKeys,
		`,"scenario":"Server deleted","successCriteria":"All rows are back\nwithin 4 hours","outcome":"FAILED"`, 1))
	out, _, err := runCLI(t, "", "kazan", "ticket", "get", "OPS-42")
	if err != nil {
		t.Fatal(err)
	}
	want := "Outcome: FAILED\nScenario: Server deleted\nSuccess Criteria: All rows are back\nwithin 4 hours\n"
	if !strings.Contains(out, want) {
		t.Errorf("out lacks %q:\n%s", want, out)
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
