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
	idPlaybook1  = "e0000000-0000-4000-8000-000000000001"
	idPlaybook2  = "e0000000-0000-4000-8000-000000000002"
	playbooksURL = "/kazan/playbooks"
	ticketURL    = "/kazan/boards/" + idOps + "/tickets/" + idT42
)

// playbookLookup serves the playbook KPBK-01.
func playbookLookup(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	respondKey(t, api, playbooksURL, "KPBK-01",
		`{"data":[{"id":"`+idPlaybook1+`","key":"KPBK-01","number":1,"title":"Ransomware","runbookCount":2}]}`)
}

// ofType is ticket JSON of OPS-42 with type typ instead of BUG.
func ofType(typ, title string) string {
	return strings.Replace(ticketJSON(idT42, "OPS-42", title, idOps, "OPS"), `"type":"BUG"`, `"type":"`+typ+`"`, 1)
}

// keyLookupAs makes the key lookup of OPS-42 read a ticket of type typ.
func keyLookupAs(api *clitest.MockAPI, typ string) {
	api.RespondTicketKey("OPS-42", `{"data":`+ofType(typ, "Drill")+`}`)
}

// drillDetail is OPS-42 as a DRILL ticket with drill, the JSON of its drill object.
func drillDetail(drill string) string {
	return `{"data":` + strings.TrimSuffix(ofType("DRILL", "Drill"), "}") + `,"drill":` + drill + `}}`
}

// responseDrill is a yearly response exercise of KPBK-01.
const responseDrill = `{"type":"RESPONSE_EXERCISE","runbookId":null,"runbookKey":null,"runbookTitle":null,` +
	`"playbookId":"` + idPlaybook1 + `","playbookKey":"KPBK-01","playbookTitle":"Ransomware","intervalMonths":12,` +
	`"previousTicketId":null,"previousTicketKey":null,"nextTicketId":null,"nextTicketKey":null,"hypothesis":null,` +
	`"scope":null,"allowedFaults":null,"abortConditions":null,"rollback":null` + outcomeKeys + `}`

// chaosWithPlaybook is a one-off chaos experiment that puts KPBK-01 under test.
const chaosWithPlaybook = `{"type":"CHAOS_EXPERIMENT","runbookId":null,"playbookId":"` + idPlaybook1 + `",` +
	`"playbookKey":"KPBK-01","playbookTitle":"Ransomware","intervalMonths":null,` +
	`"hypothesis":"Writes resume within 60 seconds","scope":"Staging database cluster",` +
	`"allowedFaults":"Stop the primary node","abortConditions":"Errors above 5% for 2 minutes",` +
	`"rollback":"Start the primary node again"` + outcomeKeys + `}`

// incidentDetail is OPS-42 as an INCIDENT ticket worked by KPBK-01.
func incidentDetail() string {
	return `{"data":` + strings.TrimSuffix(ofType("INCIDENT", "Outage"), "}") +
		`,"playbookId":"` + idPlaybook1 + `","playbookKey":"KPBK-01","playbookTitle":"Ransomware"}}`
}

// playbookUpdateAPI serves OPS-42 as a ticket of type typ, whose detail is detail, and answers
// its update.
func playbookUpdateAPI(t *testing.T, typ, detail string) *clitest.MockAPI {
	t.Helper()
	api := updateDrillAPI(t, detail)
	keyLookupAs(api, typ)
	return api
}

func TestCreateResponseExerciseResolvesThePlaybook(t *testing.T) {
	api := newTicketAPI(t)
	playbookLookup(t, api)
	respondCreated(api)
	if _, err := drillCreate(t, `{"type":"RESPONSE_EXERCISE","intervalMonths":12}`, "--playbook", "kpbk-01"); err != nil {
		t.Fatal(err)
	}
	got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")
	want := map[string]any{"type": "RESPONSE_EXERCISE", "playbookId": idPlaybook1, "intervalMonths": float64(12)}
	if !reflect.DeepEqual(got["drill"], want) {
		t.Errorf("drill = %v\nwant    %v", got["drill"], want)
	}
	if _, ok := got["playbookId"]; ok {
		t.Errorf("a drill's playbook was sent as the incident's: %v", got)
	}
}

func TestCreateChaosExperimentTakesAnOptionalPlaybook(t *testing.T) {
	api := newTicketAPI(t)
	respondCreated(api)
	if _, err := drillCreate(t, chaosDrill("", ""), "--playbook", idPlaybook2); err != nil {
		t.Fatal(err)
	}
	want := map[string]any{"type": "CHAOS_EXPERIMENT", "playbookId": idPlaybook2}
	for k, v := range chaosBody {
		want[k] = v
	}
	if got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")["drill"]; !reflect.DeepEqual(got, want) {
		t.Errorf("drill = %v\nwant    %v", got, want)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "GET "+playbooksURL) {
			t.Errorf("a playbook id was looked up: %v", api.Calls())
		}
	}
}

func TestCreateIncidentSendsItsPlaybook(t *testing.T) {
	api := newTicketAPI(t)
	playbookLookup(t, api)
	respondCreated(api)
	_, _, err := createTicket(t, `{"title":"Outage","type":"INCIDENT","priority":"P1","status":"TODO","missionRank":"S"}`,
		"--playbook", "KPBK-01")
	if err != nil {
		t.Fatal(err)
	}
	got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")
	if got["playbookId"] != idPlaybook1 || got["drill"] != nil {
		t.Errorf("body = %v", got)
	}
}

func TestCreatePlaybookRefusalsMakeNoCall(t *testing.T) {
	for _, tt := range []struct {
		name, object string
		flags        []string
		want         string
	}{
		{"playbook on a bug", newTicket("x", ""), []string{"--playbook", "KPBK-01"},
			"--playbook applies only to an INCIDENT or a DRILL ticket"},
		{"flag beside the incident's key", `{"title":"Outage","type":"INCIDENT","priority":"P1","status":"TODO",` +
			`"missionRank":"S","playbookId":"` + idPlaybook1 + `"}`, []string{"--playbook", "KPBK-01"},
			"give the playbook either as --playbook or as playbookId, not both"},
		{"flag beside the drill's key", drillObject(`{"type":"RESPONSE_EXERCISE","playbookId":"` + idPlaybook1 + `"}`),
			[]string{"--playbook", "KPBK-01"}, "give the playbook either as --playbook or as drill.playbookId, not both"},
		{"empty flag", newTicket("x", ""), []string{"--playbook", " "},
			`--playbook is empty; give a value, or clear the playbook with "playbookId": null`},
	} {
		t.Run(tt.name, func(t *testing.T) {
			api := newTicketAPI(t)
			_, _, err := createTicket(t, tt.object, tt.flags...)
			if err == nil || err.Error() != tt.want {
				t.Fatalf("err = %v, want %s", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
	_, _, err := runCLI(t, "", "kazan", "ticket", "create", "--clear-playbook")
	if err == nil || !strings.Contains(err.Error(), "unknown flag: --clear-playbook") {
		t.Errorf("err = %v", err)
	}
}

func TestCreateUnknownPlaybookExits2(t *testing.T) {
	api := newTicketAPI(t)
	respondKey(t, api, playbooksURL, "KPBK-09", `{"data":[]}`)
	_, err := drillCreate(t, `{"type":"RESPONSE_EXERCISE"}`, "--playbook", "KPBK-09")
	if err == nil || client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "--playbook: KAZ_NOT_033: playbook KPBK-09 not found") {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
	noWrite(t, api)
}

func TestUpdateProcedureTestToResponseExerciseDropsTheRunbook(t *testing.T) {
	api := updateDrillAPI(t, procedureDetail())
	playbookLookup(t, api)
	if _, _, err := updateTicket(t, `{"drill": {"type": "RESPONSE_EXERCISE"}}`, "--playbook", "KPBK-01"); err != nil {
		t.Fatal(err)
	}
	want := procedureDrill(map[string]any{"type": "RESPONSE_EXERCISE", "runbookId": nil, "playbookId": idPlaybook1})
	if got := updatedDrill(t, api); !reflect.DeepEqual(got, want) {
		t.Errorf("drill = %v\nwant    %v", got, want)
	}
}

func TestUpdateDrillKeepsOrDropsTheStoredPlaybook(t *testing.T) {
	drill := func(typ string, playbook, interval any, chaos bool) map[string]any {
		want := map[string]any{"type": typ, "runbookId": nil, "playbookId": playbook, "intervalMonths": interval}
		for _, k := range chaosKeys {
			want[k] = nil
			if chaos {
				want[k] = chaosBody[k]
			}
		}
		for _, k := range []string{"scenario", "successCriteria", "outcome"} {
			want[k] = nil
		}
		return want
	}
	tests := []struct {
		name   string
		detail string
		object string
		flags  []string
		want   map[string]any
	}{
		{"chaos interval keeps it", chaosWithPlaybook, `{"drill": {"intervalMonths": 3}}`, nil,
			drill("CHAOS_EXPERIMENT", idPlaybook1, float64(3), true)},
		{"chaos null drops it", chaosWithPlaybook, `{"drill": {"playbookId": null}}`, nil,
			drill("CHAOS_EXPERIMENT", nil, nil, true)},
		{"chaos new one replaces it", chaosWithPlaybook, `{}`, []string{"--playbook", idPlaybook2},
			drill("CHAOS_EXPERIMENT", idPlaybook2, nil, true)},
		{"response exercise interval keeps it", responseDrill, `{"drill": {"intervalMonths": 6}}`, nil,
			drill("RESPONSE_EXERCISE", idPlaybook1, float64(6), false)},
		{"response exercise to chaos keeps it", responseDrill, `{"drill": ` + chaosDrill("", "") + `}`, nil,
			drill("CHAOS_EXPERIMENT", idPlaybook1, float64(12), true)},
		{"chaos to response exercise keeps it", chaosWithPlaybook, `{"drill": {"type": "RESPONSE_EXERCISE"}}`, nil,
			drill("RESPONSE_EXERCISE", idPlaybook1, nil, false)},
		{"response exercise to procedure test drops it", responseDrill, `{"drill": {"type": "PROCEDURE_TEST"}}`,
			[]string{"--runbook", idRunbook4}, procedureDrill(map[string]any{"runbookId": idRunbook4, "intervalMonths": float64(12)})},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := playbookUpdateAPI(t, "DRILL", drillDetail(tt.detail))
			if _, _, err := updateTicket(t, tt.object, tt.flags...); err != nil {
				t.Fatal(err)
			}
			body := sentBody(t, api)
			if got := body["drill"]; !reflect.DeepEqual(got, tt.want) {
				t.Errorf("drill = %v\nwant    %v", got, tt.want)
			}
			if body["playbookId"] != nil {
				t.Errorf("a drill's playbook was sent as the incident's: %v", body)
			}
		})
	}
}

func TestUpdateDrillPlaybookRefusalsSendNoUpdate(t *testing.T) {
	tests := []struct {
		name   string
		detail string
		object string
		flags  []string
		want   string
	}{
		{"move to response exercise without playbook", procedureDetail(), `{"drill": {"type": "RESPONSE_EXERCISE"}}`, nil,
			"a RESPONSE_EXERCISE drill needs drill.playbookId or --playbook, the playbook whose response it rehearses"},
		{"playbook on a stored procedure test", procedureDetail(), `{}`, []string{"--playbook", idPlaybook1},
			"drill.playbookId and --playbook do not apply to a PROCEDURE_TEST drill"},
		{"null on a stored response exercise", drillDetail(responseDrill), `{"drill": {"playbookId": null}}`, nil,
			"a RESPONSE_EXERCISE drill needs drill.playbookId or --playbook"},
		{"runbook on a stored response exercise", drillDetail(responseDrill), `{}`, []string{"--runbook", idRunbook4},
			"drill.runbookId and --runbook apply only to a PROCEDURE_TEST drill"},
		{"chaos field on a stored response exercise", drillDetail(responseDrill), `{"drill": {"rollback": "r"}}`, nil,
			"drill.rollback applies only to a CHAOS_EXPERIMENT drill"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := playbookUpdateAPI(t, "DRILL", tt.detail)
			_, _, err := updateTicket(t, tt.object, tt.flags...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			noWrite(t, api)
		})
	}
}

func TestUpdatePlaybookRefusalsBeforeAnyCall(t *testing.T) {
	tests := []struct {
		name   string
		object string
		flags  []string
		want   string
	}{
		{"empty playbook", `{}`, []string{"--playbook", " "}, `--playbook is empty; give a value, or clear the playbook with "playbookId": null`},
		{"bare playbook number", `{}`, []string{"--playbook", "2"}, "KPBK-02"},
		{"playbook beside its key", `{"playbookId": null}`, []string{"--playbook", "KPBK-01"},
			"give the playbook either as --playbook or as playbookId, not both"},
		{"playbook beside the drill's key", `{"drill": {"playbookId": null}}`, []string{"--playbook", "KPBK-01"},
			"give the playbook either as --playbook or as drill.playbookId, not both"},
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

func TestUpdateIncidentPlaybook(t *testing.T) {
	tests := []struct {
		name   string
		stored string
		object string
		flags  []string
		want   any
	}{
		{"set by key", `,"playbookId":null`, `{}`, []string{"--playbook", "KPBK-01"}, idPlaybook1},
		{"clear", "", `{"playbookId": null}`, nil, nil},
		{"replace by id", "", `{}`, []string{"--playbook", idPlaybook2}, idPlaybook2},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := playbookUpdateAPI(t, "INCIDENT", strings.Replace(incidentDetail(), "}}", tt.stored+"}}", 1))
			playbookLookup(t, api)
			if _, _, err := updateTicket(t, tt.object, tt.flags...); err != nil {
				t.Fatal(err)
			}
			body := sentBody(t, api)
			if body["playbookId"] != tt.want || body["drill"] != nil || body["type"] != "INCIDENT" {
				t.Errorf("body = %v", body)
			}
		})
	}
}

func TestUpdatePlaybookByIDTakesTheTypeOfTheDetail(t *testing.T) {
	api := updateDrillAPI(t, strings.Replace(incidentDetail(), "}}", `,"playbookId":null}}`, 1))
	playbookLookup(t, api)
	if _, _, err := runCLI(t, `{}`, "kazan", "ticket", "update", idT42, "--playbook", "KPBK-01"); err != nil {
		t.Fatal(err)
	}
	if got := sentBody(t, api)["playbookId"]; got != idPlaybook1 {
		t.Errorf("playbookId = %v", got)
	}
}

func TestUpdatePlaybookOnAnotherTypeIsRefused(t *testing.T) {
	api := updateDrillAPI(t, plainDetail(""))
	_, _, err := updateTicket(t, `{}`, "--playbook", "KPBK-01")
	if err == nil || !strings.Contains(err.Error(), "ticket OPS-42 is a BUG: --playbook applies only to") {
		t.Fatalf("err = %v", err)
	}
	noWrite(t, api)
}

func TestGetPrintsTheDrillPlaybook(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET "+ticketURL, http.StatusOK, drillDetail(responseDrill))
	out, _, err := runCLI(t, "", "kazan", "ticket", "get", "OPS-42")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{"Drill Type: RESPONSE_EXERCISE\n", "Playbook: KPBK-01 Ransomware\n", "Interval: every 12 months\n"} {
		if !strings.Contains(out, want) {
			t.Errorf("out lacks %q:\n%s", want, out)
		}
	}
	if strings.Contains(out, "Runbook:") {
		t.Errorf("out = %s", out)
	}
}

func TestGetPrintsTheIncidentPlaybookAndADeletedOne(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET "+ticketURL, http.StatusOK, incidentDetail())
	out, _, err := runCLI(t, "", "kazan", "ticket", "get", "OPS-42")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Playbook: KPBK-01 Ransomware\n") {
		t.Errorf("out = %s", out)
	}

	api = newTicketAPI(t)
	deleted := strings.Replace(strings.Replace(incidentDetail(), `"playbookKey":"KPBK-01"`, `"playbookKey":null`, 1),
		`"playbookTitle":"Ransomware"`, `"playbookTitle":null`, 1)
	api.Respond("GET "+ticketURL, http.StatusOK, deleted)
	out, _, err = runCLI(t, "", "kazan", "ticket", "get", "OPS-42")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Playbook: "+idPlaybook1+" (deleted)\n") {
		t.Errorf("out = %s", out)
	}
}
