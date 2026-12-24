package ticket

import (
	"encoding/json"
	"errors"
	"net/http"
	"os"
	"path/filepath"
	"reflect"
	"regexp"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

// bodyOf decodes the body of the first request on route into a map.
func bodyOf(t *testing.T, api *clitest.MockAPI, route string) map[string]any {
	t.Helper()
	var got map[string]any
	if err := json.Unmarshal([]byte(api.Request(route).Body), &got); err != nil {
		t.Fatalf("body of %s: %v", route, err)
	}
	return got
}

// captureQuery answers route with body and keeps the query string of its last request.
func captureQuery(api *clitest.MockAPI, route, body string, query *string) {
	api.Handle(route, func(w http.ResponseWriter, r *http.Request) {
		*query = r.URL.RawQuery
		clitest.WriteJSON(w, body)
	})
}

func TestListWithoutArgumentsListsTheBacklog(t *testing.T) {
	api := newTicketAPI(t)
	var query string
	captureQuery(api, "GET /kazan/boards/"+idOps+"/tickets",
		`{"data":[`+ticketJSON(idT42, "OPS-42", "Login crash", idOps, "OPS")+`]}`, &query)
	out, _, err := runCLI(t, "", "kazan", "ticket", "list", "--status", "todo,in_progress")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(out, "Backlog\n\n") || !strings.Contains(out, "OPS-42") || !strings.Contains(out, "Showing 1 tickets") {
		t.Errorf("out =\n%s", out)
	}
	if !strings.Contains(query, "backlogId="+idBacklog) || !strings.Contains(query, "statuses=TODO&statuses=IN_PROGRESS") {
		t.Errorf("query = %s", query)
	}
}

// withSubTickets is ticketJSON with sub-tickets.
func withSubTickets(id, key, title string, subTickets ...string) string {
	return strings.TrimSuffix(ticketJSON(id, key, title, idOps, "OPS"), "}") +
		`,"subTickets":[` + strings.Join(subTickets, ",") + `]}`
}

func TestAllWithSearchShowsTheMatchingSubTicketsUnderTheirTicket(t *testing.T) {
	api := newTicketAPI(t)
	grandchild := withSubTickets("g1", "OPS-52", "Locked out of the org")
	child := withSubTickets("c1", "OPS-51", "Approval flow", grandchild)
	sibling := withSubTickets("c2", "OPS-53", "Unrelated sibling")
	direct := strings.Replace(withSubTickets("c3", "OPS-54", "LOCKED OUT on sign-in"),
		`"sprint":{"id":"`+idSprint3+`","name":"Sprint 3"}`, `"sprint":null`, 1)
	parent := withSubTickets("p1", "OPS-50", "Go-live", child, sibling, direct)
	var query string
	captureQuery(api, "GET /kazan/tickets", `{"data":[`+parent+`]}`, &query)

	out, _, err := runCLI(t, "", "kazan", "ticket", "all", "--search", "locked out")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{"OPS-50", "└ OPS-51", "  └ OPS-52", "└ OPS-54",
		"Showing 1 tickets and 3 sub-tickets that match the search"} {
		if !strings.Contains(out, want) {
			t.Errorf("out lacks %q:\n%s", want, out)
		}
	}
	if !regexp.MustCompile(`└ OPS-54 .*Backlog`).MatchString(out) {
		t.Errorf("a sub-ticket without a sprint is not shown in the backlog:\n%s", out)
	}
	if strings.Contains(out, "OPS-53") {
		t.Errorf("out lists the sibling that does not match:\n%s", out)
	}
	if !strings.Contains(query, "search=locked+out") {
		t.Errorf("query = %s", query)
	}
}

func TestListWithoutSearchShowsNoSubTickets(t *testing.T) {
	api := newTicketAPI(t)
	parent := strings.TrimSuffix(ticketJSON("p1", "OPS-50", "Go-live", idOps, "OPS"), "}") +
		`,"subTickets":[` + ticketJSON("c1", "OPS-51", "Approval flow", idOps, "OPS") + `]}`
	api.Respond("GET /kazan/tickets", http.StatusOK, `{"data":[`+parent+`]}`)

	out, _, err := runCLI(t, "", "kazan", "ticket", "all")
	if err != nil {
		t.Fatal(err)
	}
	if strings.Contains(out, "OPS-51") || !strings.Contains(out, "Showing 1 tickets\n") {
		t.Errorf("out =\n%s", out)
	}
}

func TestListSprintByName(t *testing.T) {
	api := newTicketAPI(t)
	var query string
	captureQuery(api, "GET /kazan/boards/"+idOps+"/tickets", `{"data":[]}`, &query)
	out, _, err := runCLI(t, "", "kazan", "ticket", "list", "Sprint", "3")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Sprint: Sprint 3 (ACTIVE)\n\nNo tickets found.\n" {
		t.Errorf("out = %q", out)
	}
	if !strings.Contains(query, "sprintId="+idSprint3) {
		t.Errorf("query = %s", query)
	}
}

func TestListBadStatusMakesNoCall(t *testing.T) {
	api := newTicketAPI(t)
	_, _, err := runCLI(t, "", "kazan", "ticket", "list", "--status", "NOPE")
	if err == nil || !strings.Contains(err.Error(), "--status") {
		t.Fatalf("err = %v", err)
	}
	if len(api.Calls()) != 0 {
		t.Errorf("calls = %v", api.Calls())
	}
}

func TestAllNarrowsToBoards(t *testing.T) {
	api := newTicketAPI(t)
	var query string
	captureQuery(api, "GET /kazan/tickets", `{"data":[]}`, &query)
	out, _, err := runCLI(t, "", "kazan", "ticket", "all", "--boards", "kagi")
	if err != nil || out != "No tickets found.\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if !strings.Contains(query, "boardIds="+idKagi) {
		t.Errorf("query = %s", query)
	}
}

func TestMineFiltersOnTheSignedInUser(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /users/me", http.StatusOK, clitest.UserMeJSON)
	var query string
	captureQuery(api, "GET /kazan/tickets", `{"data":[]}`, &query)
	out, _, err := runCLI(t, "", "kazan", "ticket", "mine")
	if err != nil || out != "No tickets assigned to you.\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if !strings.Contains(query, "assigneeIds=u1") {
		t.Errorf("query = %s", query)
	}
}

func TestGetByKey(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK,
		`{"data":`+strings.TrimSuffix(ticketJSON(idT42, "OPS-42", "Login crash", idOps, "OPS"), "}")+`,"description":"line one\nline two"}}`)
	out, _, err := runCLI(t, "", "kazan", "ticket", "get", "ops-42")
	if err != nil {
		t.Fatal(err)
	}
	for _, part := range []string{"OPS-42", "Login crash", "line one\nline two", "Ada Lovelace"} {
		if !strings.Contains(out, part) {
			t.Errorf("out missing %q:\n%s", part, out)
		}
	}
}

func TestGetUnknownKeyExitsTwo(t *testing.T) {
	api := newTicketAPI(t)
	api.RespondTicketKey("OPS-99", "")
	_, _, err := runCLI(t, "", "kazan", "ticket", "get", "OPS-99")
	if err == nil || err.Error() != `ticket "OPS-99" not found` || client.ExitCode(err) != 2 {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
}

func TestGetUnknownPrefixExitsTwo(t *testing.T) {
	newTicketAPI(t)
	_, _, err := runCLI(t, "", "kazan", "ticket", "get", "ZZZ-1")
	if err == nil || !strings.Contains(err.Error(), `no board with prefix "ZZZ"`) || client.ExitCode(err) != 2 {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
}

func TestGetWarnsWhenBoardDiffers(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idKagi+"/tickets/"+idK7, http.StatusOK,
		`{"data":`+ticketJSON(idK7, "KAGI-7", "Vault", idKagi, "KAGI")+`}`)
	_, errOut, err := runCLI(t, "", "kazan", "--board", "ops", "ticket", "get", "KAGI-7")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(errOut, "Warning: KAGI-7 is on board") {
		t.Errorf("stderr = %q", errOut)
	}
}

func TestCreateSendsTheObjectAsReadToTheSprint(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("POST /kazan/boards/"+idOps+"/tickets", http.StatusCreated,
		`{"data":`+ticketJSON(idT43, "OPS-43", "Logout", idOps, "OPS")+`}`)
	out, _, err := createTicket(t, `{"title":"Logout","type":"FEATURE","priority":"HIGH","status":"TODO","missionRank":"S",`+
		`"weight":3,"dueDate":"2027-01-31T17:00:00+01:00","description":"  Sign-out hangs  "}`, "--sprint", "sprint")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Created ticket OPS-43: Logout\n" {
		t.Errorf("out %q", out)
	}
	got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")
	if got["type"] != "FEATURE" || got["sprintId"] != idSprint3 || got["missionRank"] != "S" || got["weight"] != float64(3) ||
		got["dueDate"] != "2027-01-31T17:00:00+01:00" || got["description"] != "  Sign-out hangs  " {
		t.Errorf("body = %v", got)
	}
	if _, ok := got["backlogId"]; ok {
		t.Errorf("a ticket put in a sprint was also put in the backlog: %v", got)
	}
}

func TestCreateWithoutPlacementGoesToTheBacklog(t *testing.T) {
	api := newTicketAPI(t)
	respondCreated(api)
	if _, _, err := createTicket(t, newTicket("Logout", "")); err != nil {
		t.Fatal(err)
	}
	if got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets"); got["backlogId"] != idBacklog || got["sprintId"] != nil {
		t.Errorf("body = %v", got)
	}
}

func TestCreateSendsAFieldTheLiveSchemaAddsAtBothLevels(t *testing.T) {
	api := newTicketAPI(t)
	doc := strings.Replace(ticketDoc, `"title":{"type":"string"},"description"`, `"title":{"type":"string"},"severity":{"type":"string"},"description"`, 1)
	api.Respond("GET /v3/api-docs", http.StatusOK, strings.Replace(doc, `"rollback":{"type":"string"}`,
		`"rollback":{"type":"string"},"blastRadius":{"type":"string"}`, 1))
	respondCreated(api)
	drill := `,"drill":{"type":"CHAOS_EXPERIMENT","hypothesis":"h","scope":"s","allowedFaults":"a","abortConditions":"c",` +
		`"rollback":"r","blastRadius":"one pod"}`
	if _, _, err := createTicket(t, strings.Replace(newTicket("Chaos", `,"severity":"S2"`+drill), `"BUG"`, `"DRILL"`, 1)); err != nil {
		t.Fatal(err)
	}
	got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")
	sent, _ := got["drill"].(map[string]any)
	if got["severity"] != "S2" || sent["blastRadius"] != "one pod" || got["backlogId"] != idBacklog {
		t.Errorf("body = %v", got)
	}
}

func TestCreateRefusalsMakeNoCall(t *testing.T) {
	type refusal struct {
		name, object string
		flags        []string
		want         string
	}
	tests := []refusal{
		{"retired type", strings.Replace(newTicket("x", ""), `"BUG"`, `"TASK"`, 1), nil,
			`"type" TASK is now FEATURE; give "type": "FEATURE"`},
		{"type not in the API's spelling", strings.Replace(newTicket("x", ""), `"BUG"`, `"bug"`, 1), nil,
			`invalid "type" value "bug": allowed values are BUG, FEATURE,`},
		{"unknown priority", strings.Replace(newTicket("x", ""), `"HIGH"`, `"URGENT"`, 1), nil,
			`invalid "priority" value "URGENT": allowed values are LOWEST, LOW, MEDIUM, HIGH, HIGHEST, P1, P2, P3`},
		{"status not in the API's spelling", strings.Replace(newTicket("x", ""), `"TODO"`, `"todo"`, 1), nil,
			`invalid "status" value "todo"`},
		{"unknown mission rank", strings.Replace(newTicket("x", ""), `"missionRank":"S"`, `"missionRank":"XXXL"`, 1), nil,
			`invalid "missionRank" value "XXXL"`},
		{"blank title", newTicket("  ", ""), nil, `"title" is required`},
		{"unknown key", newTicket("x", `,"storyPoints":3`), nil, `unknown field "storyPoints"`},
		{"misspelt key", newTicket("x", `,"Weight":3`), nil, `unknown field "Weight". Did you mean "weight"?`},
		{"wrong JSON type", newTicket("x", `,"sprintId":3`), nil, `"sprintId" holds a JSON number; give a string`},
		{"sprint key with parent flag", newTicket("x", `,"sprintId":"`+idSprint3+`"`), []string{"--parent", "OPS-42"},
			"sprintId, backlogId and --sprint cannot be given with a parent"},
		{"sprint flag with parent key", newTicket("x", `,"parentTicketId":"`+idT42+`"`), []string{"--sprint", "sprint"},
			"sprintId, backlogId and --sprint cannot be given with a parent"},
		{"backlog key with parent flag", newTicket("x", `,"backlogId":"`+idBacklog+`"`), []string{"--parent", "OPS-42"},
			"sprintId, backlogId and --sprint cannot be given with a parent"},
		{"sprint flag beside its key", newTicket("x", `,"sprintId":"`+idSprint3+`"`), []string{"--sprint", "sprint"},
			"give the sprint either as --sprint or as sprintId, not both"},
		{"assignee flag beside its key", newTicket("x", `,"assigneeIds":[]`), []string{"--assignee", "a@b.c"},
			"give the assignees either as --assignee or as assigneeIds, not both"},
		{"empty milestone flag", newTicket("x", ""), []string{"--milestone", ""},
			`--milestone is empty; give a value, or clear the milestone with "milestoneId": null`},
		{"no object", "", nil, "no JSON on stdin"},
		{"not an object", `[]`, nil, "stdin must hold one JSON object"},
	}
	for _, key := range []string{"title", "type", "priority", "status", "missionRank"} {
		var obj map[string]any
		if err := json.Unmarshal([]byte(newTicket("x", "")), &obj); err != nil {
			t.Fatal(err)
		}
		delete(obj, key)
		data, _ := json.Marshal(obj)
		tests = append(tests, refusal{"without " + key, string(data), nil, `"` + key + `" is required`})
	}
	for _, flag := range []string{"--title", "--type", "--priority", "--status", "--mission-rank", "--description", "--label",
		"--project", "--backlog", "--story-points", "--due-date", "--rca", "--lessons-learned"} {
		tests = append(tests, refusal{"removed flag " + flag, newTicket("x", ""), []string{flag, "x"}, "unknown flag: " + flag})
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newTicketAPI(t)
			_, _, err := createTicket(t, tt.object, tt.flags...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestCreateRefusesATerminalOnStdin(t *testing.T) {
	api := newTicketAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	_, _, err := createTicket(t, newTicket("x", ""))
	want := "no JSON on stdin; pass one JSON object, as 'oba kazan ticket create --help' shows"
	if err == nil || err.Error() != want {
		t.Fatalf("err = %v, want %s", err, want)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestCreateHelpListsTheLiveFields(t *testing.T) {
	newTicketAPI(t)
	out, _, err := runCLI(t, "", "kazan", "ticket", "create", "--help")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{"oba kazan ticket create --runbook KRBK-03", `"missionRank": string,  (required)`,
		`"dueDate": string (date-time)`, `under "drill"`, `"scope": string`, "--assignee", "--sprint", "--attach",
		`"type": "PROCEDURE_TEST" | "RESPONSE_EXERCISE" | "CHAOS_EXPERIMENT",  (required)`} {
		if !strings.Contains(out, want) {
			t.Errorf("help lacks %q:\n%s", want, out)
		}
	}
	for _, removed := range []string{"--title", "--mission-rank", "--drill-type", "--hypothesis"} {
		if strings.Contains(out, removed) {
			t.Errorf("help names the removed flag %s", removed)
		}
	}
}

func TestCreateHelpWithoutTheAPIStillPrints(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /v3/api-docs", http.StatusInternalServerError, `{}`)
	out, _, err := runCLI(t, "", "kazan", "ticket", "create", "--help")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Fields unavailable: ") || !strings.Contains(out, "Usage:") {
		t.Errorf("help = %s", out)
	}
}

func TestCreateWithAttachmentJSON(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("POST /kazan/boards/"+idOps+"/tickets", http.StatusCreated,
		`{"data":`+ticketJSON(idT43, "OPS-43", "Logout", idOps, "OPS")+`}`)
	api.Respond("POST /storage/attachments/exists", http.StatusOK, `{"data":{"exists":false}}`)
	api.Respond("POST /storage/attachments", http.StatusOK, `{"data":[{"id":"a1","fileName":"log.txt"}]}`)
	file := filepath.Join(t.TempDir(), "log.txt")
	if err := os.WriteFile(file, []byte("boom"), 0o600); err != nil {
		t.Fatal(err)
	}
	buf := withJSON(t)
	_, _, err := createTicket(t, newTicket("Logout", ""), "-a", file)
	if err != nil {
		t.Fatal(err)
	}
	var got struct {
		Ticket      map[string]any   `json:"ticket"`
		Attachments []map[string]any `json:"attachments"`
	}
	if err := json.Unmarshal([]byte(flush(t, buf)), &got); err != nil {
		t.Fatal(err)
	}
	if got.Ticket["key"] != "OPS-43" || len(got.Attachments) != 1 || got.Attachments[0]["fileName"] != "log.txt" {
		t.Errorf("result = %s", buf.String())
	}
}

func TestCreateUploadFailureSaysTheTicketExists(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("POST /kazan/boards/"+idOps+"/tickets", http.StatusCreated,
		`{"data":`+ticketJSON(idT43, "OPS-43", "Logout", idOps, "OPS")+`}`)
	api.Respond("POST /storage/attachments/exists", http.StatusOK, `{"data":{"exists":false}}`)
	api.Respond("POST /storage/attachments", http.StatusInternalServerError, `{"message":"disk full"}`)
	file := filepath.Join(t.TempDir(), "log.txt")
	if err := os.WriteFile(file, []byte("boom"), 0o600); err != nil {
		t.Fatal(err)
	}
	out, errOut, err := createTicket(t, newTicket("Logout", ""), "--attach", file)
	if err == nil || !strings.Contains(err.Error(), "ticket OPS-43 created, but uploading its attachments failed") {
		t.Fatalf("err = %v", err)
	}
	if !strings.Contains(out, "Created ticket OPS-43") || !strings.Contains(errOut, "WAS created") {
		t.Errorf("out %q stderr %q", out, errOut)
	}
}

func TestUpdateSendsTheWholeTicketWithTheGivenKeysAndTheReadVersion(t *testing.T) {
	api := updateDrillAPI(t, plainDetail(`,"milestone":{"id":"ms1","name":"M1"},"parentTicketId":"`+idT43+`","labels":[{"id":"l1"}]`))
	out, _, err := updateTicket(t, `{"title": "Crash", "milestoneId": null, "parentTicketId": null, "weight": 3}`)
	if err != nil {
		t.Fatal(err)
	}
	if out != "Updated ticket OPS-42: Restore drill\n" {
		t.Errorf("out = %q", out)
	}
	got := sentBody(t, api)
	want := map[string]any{"title": "Crash", "description": nil, "type": "BUG", "status": "TODO", "priority": "HIGH",
		"projectId": nil, "milestoneId": nil, "controlId": nil, "vulnerabilityId": nil, "playbookId": nil, "parentTicketId": nil,
		"percentage": float64(0), "weight": float64(3), "missionRank": "S", "rca": nil, "lessonsLearned": nil, "dueDate": nil,
		"assigneeIds": []any{"u1"}, "reviewerIds": []any{}, "labelIds": []any{"l1"}, "drill": nil, "version": float64(3)}
	if !reflect.DeepEqual(got, want) {
		t.Errorf("body = %v\nwant   %v", got, want)
	}
}

func TestUpdateStatusAloneGoesToTheStatusEndpoint(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("PUT "+ticketURL+"/status", http.StatusOK, `{"data":`+ticketJSON(idT42, "OPS-42", "Login crash", idOps, "OPS")+`}`)
	if _, _, err := updateTicket(t, `{"status": "IN_REVIEW"}`); err != nil {
		t.Fatal(err)
	}
	if got := api.Request("PUT " + ticketURL + "/status").Body; got != `{"status":"IN_REVIEW"}` {
		t.Errorf("body = %s", got)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET /kazan/boards", "GET /kazan/tickets", "PUT " + ticketURL + "/status"}) {
		t.Errorf("calls = %v", calls)
	}
}

func TestUpdateThatChangesNothingSendsNothing(t *testing.T) {
	for _, object := range []string{`{"title": "Login crash"}`, `{"status": "TODO"}`, `{}`} {
		api := updateDrillAPI(t, plainDetail(""))
		if _, _, err := updateTicket(t, object); !errors.Is(err, terminal.ErrNothingToUpdate) {
			t.Errorf("%s: err = %v", object, err)
		}
		noWrite(t, api)
	}
}

func TestUpdateChangedMeanwhileSaysToRunAgain(t *testing.T) {
	api := newTicketAPI(t)
	serveDetail(api, plainDetail(""))
	api.Respond("PUT "+ticketURL, http.StatusConflict,
		`{"error":{"code":"KAZ_STA_043","message":"The ticket was changed meanwhile; reload it and apply your change again."}}`)
	_, _, err := updateTicket(t, `{"title": "Crash"}`)
	if err == nil || !strings.Contains(err.Error(), "ticket OPS-42 was changed by someone else since it was read, so nothing "+
		"was written; run the command again: KAZ_STA_043") {
		t.Fatalf("err = %v", err)
	}
}

func TestUpdateRefusalsBeforeAnyCall(t *testing.T) {
	tests := []struct{ object, want string }{
		{`{"title": null}`, `"title" cannot be cleared; give its new value`},
		{`{"status": "done"}`, `invalid "status" value "done"`},
		{`{"type": "TASK"}`, `"type" TASK is now FEATURE`},
		{`{"clearControl": true}`, `clearControl`},
		{`{"sprintId": "` + idSprint3 + `"}`, `sprintId`},
		{`{"title": 5}`, `"title" holds a JSON number`},
	}
	for _, tt := range tests {
		api := newTicketAPI(t)
		_, _, err := updateTicket(t, tt.object)
		if err == nil || !strings.Contains(err.Error(), tt.want) {
			t.Errorf("%s: err = %v, want %q", tt.object, err, tt.want)
		}
		if calls := api.Calls(); len(calls) != 0 {
			t.Errorf("%s: calls = %v", tt.object, calls)
		}
	}
}

func TestUpdateRefusesATerminalOnStdin(t *testing.T) {
	api := newTicketAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	_, _, err := updateTicket(t, "")
	if err == nil || !strings.Contains(err.Error(), "no JSON on stdin") {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

const (
	idAgent = "0e000000-0000-4000-8000-000000000001"
	// agentReviewerRefused is the API's refusal of an agent named as a ticket reviewer.
	agentReviewerRefused = `{"error":{"code":"AGT_VAL_001","message":"This action does not apply to an agent.",` +
		`"errorValues":{"action":"TICKET_REVIEWER","userId":"` + idAgent + `"}}}`
	// agentAssignee is an assignee of kind AGENT.
	agentAssignee = `{"id":"m9","userId":"` + idAgent + `","email":"agent-1@agents.oba.invalid","firstName":"Scout",` +
		`"lastName":"","kind":"AGENT","agentRole":"CYBERSECURITY_ENGINEER","agentFlow":"ROUTINE","agentProvider":"ANTHROPIC"}`
)

// withAgentAssignee is ticketJSON with the agent as its only assignee.
func withAgentAssignee(id, key, title string) string {
	return strings.Replace(ticketJSON(id, key, title, idOps, "OPS"),
		`"assignees":[{"id":"m1","userId":"u1","email":"a@b.c","firstName":"Ada","lastName":"Lovelace"}]`,
		`"assignees":[`+agentAssignee+`]`, 1)
}

func TestUpdateWithAgentReviewerSaysWhatToDo(t *testing.T) {
	api := newTicketAPI(t)
	serveDetail(api, plainDetail(""))
	api.Respond("PUT /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusUnprocessableEntity, agentReviewerRefused)
	_, _, err := updateTicket(t, `{}`, "--reviewer", idAgent)
	if err == nil {
		t.Fatal("update with an agent reviewer succeeded")
	}
	for _, part := range []string{"failed to update ticket", "user " + idAgent + " is an agent",
		"Name a person with --reviewer", "AGT_VAL_001"} {
		if !strings.Contains(err.Error(), part) {
			t.Errorf("err lacks %q: %v", part, err)
		}
	}
	if code := client.ExitCode(err); code != 1 {
		t.Errorf("exit code = %d", code)
	}
}

func TestCreateWithAgentReviewerSaysWhatToDo(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("POST /kazan/boards/"+idOps+"/tickets", http.StatusUnprocessableEntity, agentReviewerRefused)
	_, _, err := createTicket(t, newTicket("Scan", ""), "--sprint", "sprint", "--reviewer", idAgent)
	if err == nil || !strings.Contains(err.Error(), "failed to create ticket: user "+idAgent+" is an agent") {
		t.Fatalf("err = %v", err)
	}
}

func TestGetMarksAnAgentAssignee(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK,
		`{"data":`+withAgentAssignee(idT42, "OPS-42", "Login crash")+`}`)
	out, _, err := runCLI(t, "", "kazan", "ticket", "get", "OPS-42")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Assignees: Scout (agent)") {
		t.Errorf("out =\n%s", out)
	}
}

// --json passes the assignee's kind and agent fields on as the API sent them.
func TestListMarksAnAgentAssigneeAndKeepsItsKindInJSON(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/tickets", http.StatusOK,
		`{"data":[`+withAgentAssignee(idT42, "OPS-42", "Login crash")+`]}`)
	out, _, err := runCLI(t, "", "kazan", "ticket", "list")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Scout (agent)") {
		t.Errorf("out =\n%s", out)
	}

	buf := withJSON(t)
	if _, _, err := runCLI(t, "", "kazan", "ticket", "list"); err != nil {
		t.Fatal(err)
	}
	got := flush(t, buf)
	for _, want := range []string{`"kind": "AGENT"`, `"agentRole": "CYBERSECURITY_ENGINEER"`,
		`"agentFlow": "ROUTINE"`, `"agentProvider": "ANTHROPIC"`} {
		if !strings.Contains(got, want) {
			t.Errorf("json lacks %s:\n%s", want, got)
		}
	}
}

const (
	idScout = "0e000000-0000-4000-8000-000000000002"
	// opsBoardMembers is a person and two agents, one of whose names differs from the other only in case.
	opsBoardMembers = `{"data":[` +
		`{"id":"bm1","userId":"u-ada","email":"ada@example.com","firstName":"Ada","lastName":"Lovelace","role":"MEMBER","kind":"HUMAN"},` +
		`{"id":"bm2","userId":"` + idScout + `","email":"agent-` + idScout + `@agents.oba.invalid","firstName":"Scout","lastName":"","role":"MEMBER","kind":"AGENT"},` +
		`{"id":"bm3","userId":"` + idAgent + `","email":"agent-` + idAgent + `@agents.oba.invalid","firstName":"Ranger","lastName":"","role":"MEMBER","kind":"AGENT"}]}`
)

func TestUpdateAssignsAnAgentByNameNextToAPerson(t *testing.T) {
	api := newTicketAPI(t)
	serveDetail(api, plainDetail(""))
	api.Respond("GET /organizations/"+clitest.OrgIDAcme+"/members", http.StatusOK,
		`{"data":[{"id":"m1","userId":"u-ada","email":"ada@example.com","role":"MEMBER","status":"ACTIVE"}]}`)
	api.Respond("GET /kazan/boards/"+idOps+"/members", http.StatusOK, opsBoardMembers)
	api.Respond("PUT /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK, `{"data":`+withAgentAssignee(idT42, "OPS-42", "Crash")+`}`)
	_, _, err := updateTicket(t, `{}`, "--assignee", "scout,ADA@example.com")
	if err != nil {
		t.Fatal(err)
	}
	got := bodyOf(t, api, "PUT /kazan/boards/"+idOps+"/tickets/"+idT42)
	ids, _ := got["assigneeIds"].([]any)
	if len(ids) != 2 || ids[0] != idScout || ids[1] != "u-ada" {
		t.Errorf("assigneeIds = %v", got["assigneeIds"])
	}
}

func TestUpdateAssigneeByUserIDReadsNoBoardMembers(t *testing.T) {
	api := newTicketAPI(t)
	serveDetail(api, plainDetail(""))
	api.Respond("PUT /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK, `{"data":`+ticketJSON(idT42, "OPS-42", "Crash", idOps, "OPS")+`}`)
	if _, _, err := updateTicket(t, `{}`, "--assignee", idAgent); err != nil {
		t.Fatal(err)
	}
	for _, call := range api.Calls() {
		if strings.Contains(call, "/kazan/boards/"+idOps+"/members") {
			t.Errorf("a user id read the board members: %v", api.Calls())
		}
	}
	ids, _ := bodyOf(t, api, "PUT /kazan/boards/"+idOps+"/tickets/"+idT42)["assigneeIds"].([]any)
	if len(ids) != 1 || ids[0] != idAgent {
		t.Errorf("assigneeIds = %v", ids)
	}
}

func TestUpdateAssignsAnAgentByEmailNextToAPerson(t *testing.T) {
	api := newTicketAPI(t)
	serveDetail(api, plainDetail(""))
	api.Respond("GET /organizations/"+clitest.OrgIDAcme+"/members", http.StatusOK,
		`{"data":[{"id":"m1","userId":"u-ada","email":"ada@example.com","role":"MEMBER","status":"ACTIVE"}]}`)
	api.Respond("GET /kazan/boards/"+idOps+"/members", http.StatusOK, opsBoardMembers)
	api.Respond("PUT /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK, `{"data":`+withAgentAssignee(idT42, "OPS-42", "Crash")+`}`)
	_, _, err := updateTicket(t, `{}`, "--assignee",
		"AGENT-"+idAgent+"@Agents.Oba.Invalid,ada@example.com")
	if err != nil {
		t.Fatal(err)
	}
	ids, _ := bodyOf(t, api, "PUT /kazan/boards/"+idOps+"/tickets/"+idT42)["assigneeIds"].([]any)
	if len(ids) != 2 || ids[0] != idAgent || ids[1] != "u-ada" {
		t.Errorf("assigneeIds = %v", ids)
	}
}

func TestCreateAssignsAnAgentByEmailWithoutTheOrganizationLookup(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/members", http.StatusOK, opsBoardMembers)
	api.Respond("POST /kazan/boards/"+idOps+"/tickets", http.StatusCreated, `{"data":`+withAgentAssignee(idT43, "OPS-43", "Scan")+`}`)
	if _, _, err := createTicket(t, newTicket("Scan", ""), "--sprint", "sprint",
		"--assignee", "agent-"+idScout+"@agents.oba.invalid"); err != nil {
		t.Fatal(err)
	}
	for _, call := range api.Calls() {
		if strings.Contains(call, "/organizations/"+clitest.OrgIDAcme+"/members") {
			t.Errorf("an agent email went to the organization lookup: %v", api.Calls())
		}
	}
	ids, _ := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")["assigneeIds"].([]any)
	if len(ids) != 1 || ids[0] != idScout {
		t.Errorf("assigneeIds = %v", ids)
	}
}

func TestUpdateUnknownAgentNameListsTheAgentsAndSendsNothing(t *testing.T) {
	api := newTicketAPI(t)
	serveDetail(api, plainDetail(""))
	api.Respond("GET /kazan/boards/"+idOps+"/members", http.StatusOK, opsBoardMembers)
	_, _, err := updateTicket(t, `{}`, "--assignee", "Ada Lovelace")
	if err == nil {
		t.Fatal("update with an unknown agent name succeeded")
	}
	want := `--assignee: no agent named "Ada Lovelace"; agents on the board: Scout (` + idScout + `), Ranger (` + idAgent + `)`
	if !strings.Contains(err.Error(), want) {
		t.Errorf("err = %v", err)
	}
	if code := client.ExitCode(err); code != 2 {
		t.Errorf("exit code = %d", code)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "PUT ") {
			t.Errorf("the ticket was updated: %v", api.Calls())
		}
	}
}

func TestCreateWithASharedAgentNameListsTheMatches(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/members", http.StatusOK, strings.Replace(opsBoardMembers, `"Ranger"`, `"SCOUT"`, 1))
	_, _, err := createTicket(t, newTicket("Scan", ""), "--sprint", "sprint", "--assignee", "Scout")
	if err == nil {
		t.Fatal("create with a shared agent name succeeded")
	}
	want := `--assignee: 2 agents on the board are named "Scout": Scout (` + idScout + `), SCOUT (` + idAgent + `); name one by its user id`
	if !strings.Contains(err.Error(), want) {
		t.Errorf("err = %v", err)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "POST ") {
			t.Errorf("the ticket was created: %v", api.Calls())
		}
	}
}

func TestCreateAssignsAnAgentByName(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET /kazan/boards/"+idOps+"/members", http.StatusOK, opsBoardMembers)
	api.Respond("POST /kazan/boards/"+idOps+"/tickets", http.StatusCreated, `{"data":`+withAgentAssignee(idT43, "OPS-43", "Scan")+`}`)
	if _, _, err := createTicket(t, newTicket("Scan", ""), "--sprint", "sprint", "--assignee", "ranger"); err != nil {
		t.Fatal(err)
	}
	ids, _ := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")["assigneeIds"].([]any)
	if len(ids) != 1 || ids[0] != idAgent {
		t.Errorf("assigneeIds = %v", ids)
	}
}

func TestUpdateRefusesParentOfAnotherBoard(t *testing.T) {
	api := newTicketAPI(t)
	serveDetail(api, plainDetail(""))
	_, _, err := updateTicket(t, `{}`, "--parent", "KAGI-7")
	if err == nil || !strings.Contains(err.Error(), "on another board") {
		t.Fatalf("err = %v", err)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "PUT") {
			t.Errorf("calls = %v", api.Calls())
		}
	}
}

func TestUpdateWithoutChangesMakesNoCall(t *testing.T) {
	api := newTicketAPI(t)
	_, _, err := updateTicket(t, `{}`)
	if err != terminal.ErrNothingToUpdate {
		t.Fatalf("err = %v", err)
	}
	_, _, err = updateTicket(t, `{}`, "--sprint", "x")
	if err == nil || !strings.Contains(err.Error(), "ticket update cannot change the sprint or backlog") {
		t.Fatalf("err = %v", err)
	}
	if len(api.Calls()) != 0 {
		t.Errorf("calls = %v", api.Calls())
	}
}

func TestDeleteWithoutTerminalDeletes(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("DELETE /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK, `{"data":null}`)
	out, _, err := runCLI(t, "", "kazan", "ticket", "delete", "OPS-42")
	if err != nil || out != "Deleted ticket OPS-42\n" {
		t.Fatalf("out %q err %v", out, err)
	}
}

func TestDeleteOnTerminalCanBeCancelled(t *testing.T) {
	api := newTicketAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	out, _, err := runCLI(t, "n\n", "kazan", "ticket", "delete", "OPS-42")
	if err != nil || !strings.HasSuffix(out, "Cancelled.\n") {
		t.Fatalf("out %q err %v", out, err)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "DELETE") {
			t.Errorf("calls = %v", api.Calls())
		}
	}
}

func TestRestoreTakesAnID(t *testing.T) {
	api := newTicketAPI(t)
	_, _, err := runCLI(t, "", "kazan", "ticket", "restore", "OPS-42")
	if err == nil || !strings.Contains(err.Error(), "a deleted ticket cannot be found by its key") {
		t.Fatalf("err = %v", err)
	}
	api.Respond("POST /kazan/boards/"+idKagi+"/tickets/"+idK7+"/restore", http.StatusOK, `{"data":null}`)
	out, _, err := runCLI(t, "", "kazan", "--board", "KAGI", "ticket", "restore", idK7)
	if err != nil || out != "Restored ticket "+idK7+"\n" {
		t.Fatalf("out %q err %v", out, err)
	}
}

func TestOrder(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("PUT /kazan/boards/"+idOps+"/tickets/"+idT42+"/order", http.StatusOK, `{"data":null}`)
	out, _, err := runCLI(t, "", "kazan", "ticket", "order", "OPS-42", "--order", "2")
	if err != nil || out != "Reordered ticket "+idT42+" to position 2\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if got := bodyOf(t, api, "PUT /kazan/boards/"+idOps+"/tickets/"+idT42+"/order"); got["order"] != float64(2) {
		t.Errorf("body = %v", got)
	}
}

func TestMoveToBacklog(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("POST /kazan/boards/"+idOps+"/tickets/"+idT42+"/move", http.StatusOK, `{"data":null}`)
	out, _, err := runCLI(t, "", "kazan", "ticket", "move", "OPS-42", "--backlog", "--sub-tickets", "none")
	if err != nil || out != "Moved ticket OPS-42 to Backlog\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets/"+idT42+"/move")
	if got["backlogId"] != idBacklog || got["subTicketMode"] != "NONE" {
		t.Errorf("body = %v", got)
	}
}

func TestMoveToAnotherBoardIsABulkMove(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("POST /kazan/boards/"+idKagi+"/tickets/bulk-move", http.StatusOK,
		`{"data":{"movedCount":1,"milestoneClearedTicketKeys":["OPS-42"]}}`)
	out, _, err := runCLI(t, "", "kazan", "ticket", "move", "OPS-42", "--sprint", "Sprint 3", "--target-board", "kagi")
	if err != nil {
		t.Fatal(err)
	}
	want := "Moved ticket OPS-42 to Sprint: Sprint 3 (PLANNED) on board kagi\n" +
		"Milestone cleared (the target board is not related to the milestone's board): OPS-42\n"
	if out != want {
		t.Errorf("out = %q", out)
	}
	got := bodyOf(t, api, "POST /kazan/boards/"+idKagi+"/tickets/bulk-move")
	if got["action"] != "MOVE_TO_SPRINT" || got["targetSprintId"] != idSprintK || got["targetBoardId"] != idKagi ||
		got["subTicketMode"] != "UNFINISHED" {
		t.Errorf("body = %v", got)
	}
}

func TestMoveDestinationChecksMakeNoCall(t *testing.T) {
	api := newTicketAPI(t)
	cases := [][]string{
		{"OPS-42"},
		{"OPS-42", "--backlog", "--sprint", "x"},
		{"OPS-42", "--backlog", "--target-sprint", "x"},
		{"OPS-42", "--backlog", "--target-board", "ops", "--to-board", "kagi"},
		{"OPS-42", "--backlog", "--sub-tickets", "maybe"},
	}
	for _, args := range cases {
		if _, _, err := runCLI(t, "", append([]string{"kazan", "ticket", "move"}, args...)...); err == nil {
			t.Errorf("%v: no error", args)
		}
	}
	if len(api.Calls()) != 0 {
		t.Errorf("calls = %v", api.Calls())
	}
}

func TestBulkMoveOnOneBoard(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("POST /kazan/boards/"+idOps+"/tickets/bulk-move", http.StatusOK, `{"data":{"movedCount":2}}`)
	out, _, err := runCLI(t, "", "kazan", "ticket", "bulk-move", "--tickets", "OPS-42,OPS-43", "--backlog")
	if err != nil || out != "Moved 2 tickets to Backlog\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets/bulk-move")
	if got["action"] != "MOVE_TO_BACKLOG" || got["targetBoardId"] != nil || len(got["ticketIds"].([]any)) != 2 {
		t.Errorf("body = %v", got)
	}
}

func TestBulkMoveAcrossBoardsNeedsATarget(t *testing.T) {
	newTicketAPI(t)
	_, _, err := runCLI(t, "", "kazan", "ticket", "bulk-move", "--tickets", "OPS-42,KAGI-7", "--backlog")
	if err == nil || !strings.Contains(err.Error(), "2 different boards (OPS-42 | KAGI-7)") {
		t.Fatalf("err = %v", err)
	}
}

func TestBulkDeleteNeedsYesWithoutTerminal(t *testing.T) {
	api := newTicketAPI(t)
	_, _, err := runCLI(t, "", "kazan", "ticket", "bulk-delete", "--tickets", "OPS-42,OPS-43")
	if err == nil || err.Error() != "ticket bulk-delete deletes 2 tickets: pass --yes to confirm in non-interactive mode" {
		t.Fatalf("err = %v", err)
	}
	if len(api.Calls()) != 0 {
		t.Errorf("calls = %v", api.Calls())
	}
}

func TestBulkDeletePartialFailureJSON(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("DELETE /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK, `{"data":null}`)
	api.Respond("DELETE /kazan/boards/"+idOps+"/tickets/"+idT43, http.StatusForbidden, `{"message":"no access"}`)
	buf := withJSON(t)
	out, errOut, err := runCLI(t, "", "kazan", "ticket", "bulk-delete", "--tickets", "OPS-42,OPS-43", "--yes")
	if err == nil || err.Error() != "1 of 2 tickets could not be deleted" {
		t.Fatalf("err = %v", err)
	}
	if !strings.Contains(out, "Deleted ticket OPS-42") || !strings.Contains(errOut, "Failed to delete ticket OPS-43") {
		t.Errorf("out %q stderr %q", out, errOut)
	}
	var got []map[string]any
	if err := json.Unmarshal([]byte(flush(t, buf)), &got); err != nil {
		t.Fatal(err)
	}
	if len(got) != 2 || got[0]["ok"] != true || got[1]["ok"] != false || got[1]["error"] == "" {
		t.Errorf("result = %s", buf.String())
	}
}
