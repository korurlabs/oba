package ticket

import (
	"bytes"
	"net/http"
	"strings"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/apps/kazan/boardflag"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	idOps     = "0a000000-0000-4000-8000-000000000001"
	idKagi    = "0a000000-0000-4000-8000-000000000003"
	idT42     = "0b000000-0000-4000-8000-000000000042"
	idT43     = "0b000000-0000-4000-8000-000000000043"
	idK7      = "0b000000-0000-4000-8000-000000000007"
	idBacklog = "0c000000-0000-4000-8000-000000000001"
	idSprint3 = "0d000000-0000-4000-8000-000000000003"
	idSprintK = "0d000000-0000-4000-8000-000000000009"

	treeJSON = `{"data":[` +
		`{"id":"` + idOps + `","name":"Operations","prefix":"OPS","childBoards":[]},` +
		`{"id":"` + idKagi + `","name":"Kagi","prefix":"KAGI","childBoards":[]}` +
		`],"pagination":{"currentPage":1,"last":true}}`

	sprintsJSON = `{"data":[` +
		`{"id":"` + idSprint3 + `","name":"Sprint 3","status":"ACTIVE","createdAt":"2026-11-01T00:00:00Z"}]}`
)

// ticketDoc is the API document with the ticket request schemas: every field of the create, of
// the full update and of the drill.
const ticketDoc = `{"openapi":"3.1.0","components":{"schemas":{
  "TicketCreateRequest":{"type":"object","required":["title","type","priority","status","missionRank"],"properties":{
    "title":{"type":"string"},"description":{"type":"string"},
    "type":{"type":"string","enum":["BUG","FEATURE","TECH_DEBT","IMPROVEMENT","INCIDENT","PROBLEM","REFACTOR","DRILL"]},
    "priority":{"type":"string"},"status":{"type":"string"},"weight":{"type":"integer"},"missionRank":{"type":"string"},
    "rca":{"type":"string"},"lessonsLearned":{"type":"string"},"dueDate":{"type":"string","format":"date-time"},
    "sprintId":{"type":"string","format":"uuid"},"backlogId":{"type":"string","format":"uuid"},
    "parentTicketId":{"type":"string","format":"uuid"},"projectId":{"type":"string","format":"uuid"},
    "milestoneId":{"type":"string","format":"uuid"},"controlId":{"type":"string","format":"uuid"},
    "vulnerabilityId":{"type":"string","format":"uuid"},"playbookId":{"type":"string","format":"uuid"},
    "assigneeIds":{"type":"array","items":{"type":"string","format":"uuid"}},
    "reviewerIds":{"type":"array","items":{"type":"string","format":"uuid"}},
    "labelIds":{"type":"array","items":{"type":"string","format":"uuid"}},
    "drill":{"$ref":"#/components/schemas/TicketDrillRequest"}}},
  "TicketUpdateRequest":{"type":"object","required":["title","type","priority","status","missionRank","percentage","version"],"properties":{
    "title":{"type":"string"},"description":{"type":"string"},"type":{"type":"string"},"status":{"type":"string"},
    "priority":{"type":"string"},"projectId":{"type":"string","format":"uuid"},"milestoneId":{"type":"string","format":"uuid"},
    "controlId":{"type":"string","format":"uuid"},"vulnerabilityId":{"type":"string","format":"uuid"},
    "playbookId":{"type":"string","format":"uuid"},"parentTicketId":{"type":"string","format":"uuid"},
    "percentage":{"type":"integer"},"weight":{"type":"integer"},"missionRank":{"type":"string"},"rca":{"type":"string"},
    "lessonsLearned":{"type":"string"},"dueDate":{"type":"string","format":"date-time"},
    "assigneeIds":{"type":"array","items":{"type":"string","format":"uuid"}},
    "reviewerIds":{"type":"array","items":{"type":"string","format":"uuid"}},
    "labelIds":{"type":"array","items":{"type":"string","format":"uuid"}},
    "drill":{"$ref":"#/components/schemas/TicketDrillRequest"},"version":{"type":"integer","format":"int64"}}},
  "TicketDrillRequest":{"type":"object","required":["type"],"properties":{
    "type":{"type":"string","enum":["PROCEDURE_TEST","RESPONSE_EXERCISE","CHAOS_EXPERIMENT"]},
    "runbookId":{"type":"string","format":"uuid"},"playbookId":{"type":"string","format":"uuid"},
    "intervalMonths":{"type":"integer"},"hypothesis":{"type":"string"},"scope":{"type":"string"},
    "allowedFaults":{"type":"string"},"abortConditions":{"type":"string"},"rollback":{"type":"string"},
    "scenario":{"type":"string"},"successCriteria":{"type":"string"},"outcome":{"type":"string"}}}}}}`

// newTicket is the JSON object of a create of a BUG with every required key, and extra, which
// starts with a comma, appended.
func newTicket(title, extra string) string {
	return `{"title":"` + title + `","type":"BUG","priority":"HIGH","status":"TODO","missionRank":"S"` + extra + `}`
}

// createTicket runs ticket create with object on stdin and the given flags.
func createTicket(t *testing.T, object string, flags ...string) (string, string, error) {
	t.Helper()
	return runCLI(t, object, append([]string{"kazan", "ticket", "create"}, flags...)...)
}

// detailFields are the fields only the detail of a ticket carries, as a ticket without any of them
// reads, at version 3. They go first in a detail, so that a field the fixture names wins.
const detailFields = `"description":null,"rca":null,"lessonsLearned":null,"missionRank":"S","playbookId":null,` +
	`"parentTicketId":null,"percentage":0,"weight":null,"dueDate":null,"project":null,"milestone":null,"control":null,` +
	`"vulnerability":null,"labels":[],"reviewers":[],"drill":null,"version":3`

// plainDetail is the detail of OPS-42, a BUG with extra, which starts with a comma, appended.
func plainDetail(extra string) string {
	return `{"data":` + strings.TrimSuffix(ticketJSON(idT42, "OPS-42", "Login crash", idOps, "OPS"), "}") + extra + `}}`
}

// updateTicket runs ticket update of OPS-42 with object on stdin and the given flags.
func updateTicket(t *testing.T, object string, flags ...string) (string, string, error) {
	t.Helper()
	return runCLI(t, object, append([]string{"kazan", "ticket", "update", "OPS-42"}, flags...)...)
}

// sentBody is the body of the full update of OPS-42.
func sentBody(t *testing.T, api *clitest.MockAPI) map[string]any {
	t.Helper()
	return bodyOf(t, api, "PUT "+ticketURL)
}

func ticketJSON(id, key, title, boardID, prefix string) string {
	return `{"id":"` + id + `","key":"` + key + `","title":"` + title + `","status":"TODO","priority":"HIGH",` +
		`"type":"BUG","board":{"id":"` + boardID + `","name":"Board ` + prefix + `","prefix":"` + prefix + `"},` +
		`"assignees":[{"id":"m1","userId":"u1","email":"a@b.c","firstName":"Ada","lastName":"Lovelace"}],` +
		`"sprint":{"id":"` + idSprint3 + `","name":"Sprint 3"}}`
}

// newRoot builds "oba kazan ticket" with the --board flag the kazan group carries.
func newRoot() *cobra.Command {
	root := clitest.AppRoot("kazan", NewCmd())
	for _, c := range root.Commands() {
		boardflag.Add(c)
	}
	return root
}

func runCLI(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, newRoot(), stdin, args...)
}

// newTicketAPI starts a mock API serving the board tree, the tickets OPS-42 and KAGI-7, the
// sprints and the backlog of both boards and the ticket request schemas, signed in to
// clitest.OrgIDAcme with OPS as the default board and no terminal on stdin.
func newTicketAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, false)
	api := clitest.NewMockAPI(t)
	api.Respond("GET /v3/api-docs", http.StatusOK, ticketDoc)
	api.Respond("GET /kazan/boards", http.StatusOK, treeJSON)
	api.RespondTicketKey("OPS-42", `{"data":`+ticketJSON(idT42, "OPS-42", "Login crash", idOps, "OPS")+`}`)
	api.RespondTicketKey("OPS-43", `{"data":`+ticketJSON(idT43, "OPS-43", "Logout", idOps, "OPS")+`}`)
	api.RespondTicketKey("KAGI-7", `{"data":`+ticketJSON(idK7, "KAGI-7", "Vault", idKagi, "KAGI")+`}`)
	api.Respond("GET /kazan/boards/"+idOps+"/sprints", http.StatusOK, sprintsJSON)
	api.Respond("GET /kazan/boards/"+idKagi+"/sprints", http.StatusOK,
		`{"data":[{"id":"`+idSprintK+`","name":"Sprint 3","status":"PLANNED","createdAt":"2026-11-02T00:00:00Z"}]}`)
	api.Respond("GET /kazan/boards/"+idOps+"/backlog", http.StatusOK, `{"data":{"id":"`+idBacklog+`"}}`)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	if err := config.Save(config.File{KazanBoards: map[string]string{clitest.OrgIDAcme: idOps}}); err != nil {
		t.Fatal(err)
	}
	return api
}

// withJSON turns --json on for the test and returns the buffer the result is flushed to.
func withJSON(t *testing.T) *bytes.Buffer {
	t.Helper()
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	return &buf
}

func flush(t *testing.T, buf *bytes.Buffer) string {
	t.Helper()
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	return buf.String()
}
