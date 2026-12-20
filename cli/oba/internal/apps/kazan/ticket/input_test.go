package ticket

import (
	"encoding/json"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// ticketDoc has the three ticket request schemas, reduced to the fields the tests name.
const ticketDoc = `{"openapi":"3.1.0","components":{"schemas":{
  "TicketCreateRequest":{"type":"object","required":["title"],"properties":{
    "title":{"type":"string"},"type":{"type":"string"},"controlId":{"type":"string","format":"uuid"},
    "playbookId":{"type":"string","format":"uuid"},"drill":{"$ref":"#/components/schemas/TicketDrillRequest"}}},
  "TicketUpdateRequest":{"type":"object","properties":{"title":{"type":"string"},"version":{"type":"integer"}}},
  "TicketDrillRequest":{"type":"object","required":["type"],"properties":{
    "type":{"type":"string","enum":["PROCEDURE_TEST","RESPONSE_EXERCISE","CHAOS_EXPERIMENT"]},
    "runbookId":{"type":"string"},"playbookId":{"type":"string"},"hypothesis":{"type":"string"},
    "intervalMonths":{"type":"integer"}}}}}}`

func object(t *testing.T, text string) map[string]json.RawMessage {
	t.Helper()
	var obj map[string]json.RawMessage
	if err := json.Unmarshal([]byte(text), &obj); err != nil {
		t.Fatal(err)
	}
	return obj
}

func loadTicketFields(t *testing.T, schema string) InputFields {
	t.Helper()
	api, c := newAPI(t)
	api.Respond("GET /v3/api-docs", http.StatusOK, ticketDoc)
	fields, err := LoadInputFields(c, schema)
	if err != nil {
		t.Fatal(err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v, want only the document read", calls)
	}
	return fields
}

func TestCheckKeysRefusesUnknownNestedKeyWithSuggestion(t *testing.T) {
	fields := loadTicketFields(t, CreateSchema)
	err := fields.CheckKeys(object(t, `{"title":"Chaos","type":"DRILL","drill":{"type":"CHAOS_EXPERIMENT","hypotesis":"x"}}`))
	want := `drill: unknown field "hypotesis". Did you mean "hypothesis"?`
	if err == nil || err.Error() != want {
		t.Fatalf("err = %v, want %s", err, want)
	}
}

func TestCheckKeysRefusesUnknownTopLevelKeyWithSuggestion(t *testing.T) {
	fields := loadTicketFields(t, CreateSchema)
	err := fields.CheckKeys(object(t, `{"titel":"Login crash"}`))
	want := `unknown field "titel". Did you mean "title"?`
	if err == nil || err.Error() != want {
		t.Fatalf("err = %v, want %s", err, want)
	}
}

func TestCheckKeysAcceptsKnownKeysAndNullDrill(t *testing.T) {
	fields := loadTicketFields(t, CreateSchema)
	for _, text := range []string{
		`{"title":"Restore","drill":{"type":"PROCEDURE_TEST","runbookId":"r1","intervalMonths":6}}`,
		`{"title":"Login crash","drill":null}`,
	} {
		if err := fields.CheckKeys(object(t, text)); err != nil {
			t.Errorf("%s: %v", text, err)
		}
	}
}

func TestCheckKeysReadsTheUpdateSchema(t *testing.T) {
	fields := loadTicketFields(t, UpdateSchema)
	if err := fields.CheckKeys(object(t, `{"title":"x","version":3}`)); err != nil {
		t.Fatal(err)
	}
	if err := fields.CheckKeys(object(t, `{"clearControl":true}`)); err == nil {
		t.Fatal("clearControl accepted, want unknown field")
	}
}

func TestFieldSectionListsTicketAndDrillFields(t *testing.T) {
	api, c := newAPI(t)
	api.Respond("GET /v3/api-docs", http.StatusOK, ticketDoc)
	section := FieldSection(c, CreateSchema, true)
	for _, want := range []string{`"title": string,  (required)`, `under "drill"`, `"hypothesis": string`,
		`"type": "PROCEDURE_TEST" | "RESPONSE_EXERCISE" | "CHAOS_EXPERIMENT",  (required)`} {
		if !strings.Contains(section, want) {
			t.Errorf("section lacks %q:\n%s", want, section)
		}
	}
}

func TestFieldSectionWithoutTheAPIGivesTheReason(t *testing.T) {
	api, c := newAPI(t)
	api.Respond("GET /v3/api-docs", http.StatusInternalServerError, `{}`)
	if section := FieldSection(c, CreateSchema, true); !strings.HasPrefix(section, "Fields unavailable: ") {
		t.Errorf("section = %q", section)
	}
}

func ref(value string) *string { return &value }

func TestLinksCheckRefusesALinkFlagBesideItsKey(t *testing.T) {
	for _, tt := range []struct {
		name  string
		links Links
		obj   string
		want  string
	}{
		{"control", Links{Control: ref("KCTL-01")}, `{"controlId":null}`,
			"give the control either as --control or as controlId, not both"},
		{"assignee", Links{Assignee: ref("ayse@example.com")}, `{"assigneeIds":[]}`,
			"give the assignees either as --assignee or as assigneeIds, not both"},
		{"incident playbook", Links{Playbook: ref("KPBK-01")}, `{"playbookId":"p1"}`,
			"give the playbook either as --playbook or as playbookId, not both"},
		{"drill playbook", Links{Playbook: ref("KPBK-01")}, `{"drill":{"type":"RESPONSE_EXERCISE","playbookId":"p1"}}`,
			"give the playbook either as --playbook or as drill.playbookId, not both"},
		{"runbook", Links{Runbook: ref("KRBK-01")}, `{"drill":{"type":"PROCEDURE_TEST","runbookId":"r1"}}`,
			"give the runbook either as --runbook or as drill.runbookId, not both"},
		{"sprint", Links{Sprint: ref("sprint")}, `{"sprintId":"s1"}`,
			"give the sprint either as --sprint or as sprintId, not both"},
	} {
		err := tt.links.Check(object(t, tt.obj))
		if err == nil || err.Error() != tt.want {
			t.Errorf("%s: err = %v, want %s", tt.name, err, tt.want)
		}
	}
}

func TestLinksCheckRefusesAnEmptyFlag(t *testing.T) {
	for _, tt := range []struct {
		links Links
		want  string
	}{
		{Links{Milestone: ref("")}, `--milestone is empty; give a value, or clear the milestone with "milestoneId": null`},
		{Links{Parent: ref("  ")}, `--parent is empty; give a value, or clear the parent with "parentTicketId": null`},
		{Links{Runbook: ref("")}, `--runbook is empty; give a value, or clear the runbook with "drill.runbookId": null`},
	} {
		err := tt.links.Check(object(t, `{}`))
		if err == nil || err.Error() != tt.want {
			t.Errorf("err = %v, want %s", err, tt.want)
		}
	}
}

func TestLinksCheckAcceptsFlagsWithoutTheirKeys(t *testing.T) {
	links := Links{Control: ref("KCTL-01"), Runbook: ref("KRBK-01"), Assignee: ref("ayse@example.com")}
	if err := links.Check(object(t, `{"title":"Restore","drill":{"type":"PROCEDURE_TEST"}}`)); err != nil {
		t.Fatal(err)
	}
	if err := (Links{}).Check(object(t, `{"controlId":"c1","drill":null}`)); err != nil {
		t.Fatal(err)
	}
}

func TestReadObjectRefusesATerminal(t *testing.T) {
	_, err := ReadObject(strings.NewReader(`{"title":"x"}`), true, "oba kazan ticket create")
	want := "no JSON on stdin; pass one JSON object, as 'oba kazan ticket create --help' shows"
	if err == nil || err.Error() != want {
		t.Fatalf("err = %v, want %s", err, want)
	}
}

func TestReadObjectReadsOneObject(t *testing.T) {
	obj, err := ReadObject(strings.NewReader(`{"title":"Login crash","weight":3}`), false, "oba kazan ticket create")
	if err != nil {
		t.Fatal(err)
	}
	if string(obj["title"]) != `"Login crash"` || string(obj["weight"]) != "3" {
		t.Errorf("obj = %v", obj)
	}
	if _, err := ReadObject(strings.NewReader(`["x"]`), false, "oba kazan ticket create"); err == nil {
		t.Error("an array was accepted")
	}
}

func TestDecodeCheckedReadsTheCheckedKeys(t *testing.T) {
	checked, err := DecodeChecked(object(t, `{"title":"Restore","type":"DRILL","priority":"HIGH","status":"TODO",`+
		`"missionRank":"S","parentTicketId":"p1","weight":3,"drill":{"type":"PROCEDURE_TEST","intervalMonths":6}}`))
	if err != nil {
		t.Fatal(err)
	}
	if *checked.Type != "DRILL" || *checked.MissionRank != "S" || *checked.ParentTicketID != "p1" || checked.SprintID != nil {
		t.Errorf("checked = %+v", checked)
	}
	if checked.Drill == nil || checked.Drill.Type != "PROCEDURE_TEST" || *checked.Drill.IntervalMonths != 6 {
		t.Errorf("drill = %+v", checked.Drill)
	}
}

func TestDecodeCheckedNamesTheKeyOfAWrongType(t *testing.T) {
	for _, tt := range []struct{ obj, want string }{
		{`{"type":7}`, `"type" holds a JSON number; give a string`},
		{`{"drill":{"type":"PROCEDURE_TEST","intervalMonths":"6"}}`, `"drill.intervalMonths" holds a JSON string; give a int`},
	} {
		_, err := DecodeChecked(object(t, tt.obj))
		if err == nil || err.Error() != tt.want {
			t.Errorf("%s: err = %v, want %s", tt.obj, err, tt.want)
		}
	}
}

func TestFullUpdateRequestKeepsEveryFieldOfTheDetail(t *testing.T) {
	var detail client.TicketDetail
	if err := json.Unmarshal([]byte(`{"id":"t1","key":"OPS-12","title":"Restore drill","description":"<p>Why</p>",
		"type":"DRILL","status":"IN_PROGRESS","priority":"HIGH","missionRank":"M","percentage":40,"weight":5,
		"dueDate":"2027-01-31T23:59:59Z","rca":null,"lessonsLearned":"Keep backups","playbookId":null,
		"project":{"id":"pr1","name":"Infra"},"milestone":{"id":"m1","name":"Q1"},"control":{"id":"c1","key":"KCTL-01"},
		"vulnerability":{"id":"v1","key":"KVE-07"},"parentTicketId":"t0",
		"assignees":[{"id":"a1","userId":"u1"},{"id":"a2","userId":"u2"}],"reviewers":[{"id":"r1","userId":"u3"}],
		"labels":[{"id":"l1","name":"ops"}],"version":7,
		"drill":{"type":"PROCEDURE_TEST","runbookId":"rb1","runbookKey":"KRBK-01","intervalMonths":6,"nextTicketKey":"OPS-13"}}`),
		&detail); err != nil {
		t.Fatal(err)
	}
	got, _ := json.Marshal(fullUpdateRequest(detail))
	want := `{"title":"Restore drill","description":"\u003cp\u003eWhy\u003c/p\u003e","type":"DRILL","status":"IN_PROGRESS",` +
		`"priority":"HIGH","projectId":"pr1","milestoneId":"m1","controlId":"c1","vulnerabilityId":"v1","playbookId":null,` +
		`"parentTicketId":"t0","percentage":40,"weight":5,"missionRank":"M","rca":null,"lessonsLearned":"Keep backups",` +
		`"dueDate":"2027-01-31T23:59:59Z","assigneeIds":["u1","u2"],"reviewerIds":["u3"],"labelIds":["l1"],` +
		`"drill":{"type":"PROCEDURE_TEST","runbookId":"rb1","intervalMonths":6},"version":7}`
	if string(got) != want {
		t.Errorf("request =\n%s\nwant\n%s", got, want)
	}
}

func TestFullUpdateRequestSendsNullsAndEmptyListsForATicketWithoutLinks(t *testing.T) {
	var detail client.TicketDetail
	if err := json.Unmarshal([]byte(`{"title":"Login crash","type":"BUG","status":"TODO","priority":"LOW",`+
		`"missionRank":"S","percentage":0,"version":0}`), &detail); err != nil {
		t.Fatal(err)
	}
	got, _ := json.Marshal(fullUpdateRequest(detail))
	want := `{"title":"Login crash","description":null,"type":"BUG","status":"TODO","priority":"LOW","projectId":null,` +
		`"milestoneId":null,"controlId":null,"vulnerabilityId":null,"playbookId":null,"parentTicketId":null,` +
		`"percentage":0,"weight":null,"missionRank":"S","rca":null,"lessonsLearned":null,"dueDate":null,` +
		`"assigneeIds":[],"reviewerIds":[],"labelIds":[],"drill":null,"version":0}`
	if string(got) != want {
		t.Errorf("request =\n%s\nwant\n%s", got, want)
	}
}
