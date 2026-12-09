package compliance

import (
	"net/http"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

// A drill ticket and a feature ticket as the ticket list sends them, and the API's refusal of DRILL
// evidence whose ticket is not a drill ticket the user can cite.
const (
	idDrillTicket   = "0b9d4c1e-0000-4000-8000-000000000442"
	idFeatureTicket = "0b9d4c1e-0000-4000-8000-000000000443"
	drillTicketJSON = `{"data":{"id":"` + idDrillTicket + `","key":"OPS-42","title":"Restore drill December","type":"DRILL"}}`
	drillRefusal    = `{"success":false,"error":{"code":"KAZ_VAL_087",` +
		`"message":"Drill evidence must cite a Drill ticket of this organization.",` +
		`"errorValues":{"type":"DRILL","sourceId":"` + idFeatureTicket + `"}}}`
	kevd09JSON = `{"id":"` + idKEVD09 + `","key":"KEVD-09","number":9,"title":"Restore drill December","description":null,` +
		`"type":"DRILL","pullRequestId":null,"ticketId":"` + idDrillTicket + `","ticketKey":"OPS-42",` +
		`"ticketTitle":"Restore drill December","backupRunId":null,"collectedAt":"2026-12-05","collectedById":null,` +
		`"validUntil":null,"controls":[],"controlIds":[],"version":1,"updatedAt":"2026-12-05T10:00:00Z"}`
	idKEVD09 = "e0000000-0000-4000-8000-000000000109"
)

const drillEvidenceIn = `{"title": "Restore drill December", "type": "DRILL", "ticketId": " ops-42 ", "collectedAt": "2026-12-05"}`

func assertCalls(t *testing.T, api *clitest.MockAPI, want ...string) {
	t.Helper()
	if calls := api.Calls(); !reflect.DeepEqual(calls, want) {
		t.Errorf("calls = %v, want %v", calls, want)
	}
}

func TestEvidenceCreateDrillResolvesTheTicketKeyToItsID(t *testing.T) {
	api := newWriteAPI(t)
	api.RespondTicketKey("OPS-42", drillTicketJSON)
	api.Respond("POST "+evidenceURL, http.StatusCreated, one(kevd09JSON))
	out, _, err := runCLI(t, drillEvidenceIn, "kazan", "compliance", "evidence", "create")
	if err != nil || out != `Created evidence KEVD-09 "Restore drill December" (`+idKEVD09+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	body := api.Request("POST " + evidenceURL).Body
	for _, s := range []string{`"type":"DRILL"`, `"ticketId":"` + idDrillTicket + `"`, `"title":"Restore drill December"`} {
		if !strings.Contains(body, s) {
			t.Errorf("body lacks %s: %s", s, body)
		}
	}
	assertCalls(t, api, "GET /kazan/tickets", "POST "+evidenceURL)
}

// A ticket id is sent as it is: only the API knows whether it is a drill ticket.
func TestEvidenceCreateDrillSendsATicketIDUnchanged(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("POST "+evidenceURL, http.StatusCreated, one(kevd09JSON))
	in := `{"title": "Restore drill December", "type": "DRILL", "ticketId": "` + idDrillTicket + `", "collectedAt": "2026-12-05"}`
	if _, _, err := runCLI(t, in, "kazan", "compliance", "evidence", "create"); err != nil {
		t.Fatal(err)
	}
	want := `{"title":"Restore drill December","type":"DRILL","ticketId":"` + idDrillTicket + `","collectedAt":"2026-12-05"}`
	if body := api.Request("POST " + evidenceURL).Body; body != want {
		t.Errorf("body = %s", body)
	}
	assertCalls(t, api, "POST "+evidenceURL)
}

func TestEvidenceCreateTicketKeyThatMatchesNothingExits2(t *testing.T) {
	api := newWriteAPI(t)
	api.RespondTicketKey("OPS-42", "")
	_, _, err := runCLI(t, drillEvidenceIn, "kazan", "compliance", "evidence", "create")
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "ticket OPS-42 not found in this organization") {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
	assertCalls(t, api, "GET /kazan/tickets")
}

func TestEvidenceCreateTicketKeyOfSeveralTicketsIsRefusedWithTheirIDs(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond(clitest.TicketKeyRoute("OPS-42"), http.StatusOK, `{"data":[`+
		`{"id":"`+idDrillTicket+`","key":"OPS-42","type":"DRILL"},{"id":"`+idFeatureTicket+`","key":"OPS-42","type":"FEATURE"}]}`)
	_, _, err := runCLI(t, drillEvidenceIn, "kazan", "compliance", "evidence", "create")
	if err == nil || !strings.Contains(err.Error(), "2 tickets have the key OPS-42; pass the id in ticketId instead") ||
		!strings.Contains(err.Error(), idDrillTicket) || !strings.Contains(err.Error(), idFeatureTicket) {
		t.Fatalf("err = %v", err)
	}
	assertCalls(t, api, "GET /kazan/tickets")
}

func TestEvidenceCreateTicketIDThatIsNeitherKeyNorIDIsRefused(t *testing.T) {
	api := newWriteAPI(t)
	in := `{"title": "Restore drill", "type": "DRILL", "ticketId": "restore drill", "collectedAt": "2026-12-05"}`
	_, _, err := runCLI(t, in, "kazan", "compliance", "evidence", "create")
	if err == nil || !strings.Contains(err.Error(), `ticketId "restore drill" is neither a ticket key, such as OPS-42, nor a ticket id`) {
		t.Fatalf("err = %v", err)
	}
	assertCalls(t, api)
}

func TestEvidenceCreateDrillRefusalNamesTheTicketAndTheRule(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("POST "+evidenceURL, http.StatusUnprocessableEntity, drillRefusal)
	in := `{"title": "Restore drill", "type": "DRILL", "ticketId": "` + idFeatureTicket + `", "collectedAt": "2026-12-05"}`
	_, _, err := runCLI(t, in, "kazan", "compliance", "evidence", "create")
	if err == nil || client.ExitCode(err) != 1 {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
	for _, s := range []string{
		"ticket " + idFeatureTicket + " cannot be cited as DRILL evidence: DRILL evidence cites a ticket of type DRILL",
		"any other ticket is cited with type TICKET",
		"KAZ_VAL_087: Drill evidence must cite a Drill ticket of this organization.",
		"sourceId: " + idFeatureTicket,
	} {
		if !strings.Contains(err.Error(), s) {
			t.Errorf("err lacks %q:\n%v", s, err)
		}
	}
}

func TestEvidenceUpdateToDrillResolvesTheKeyAndClearsTheOldSource(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, evidenceURL, "KEVD-03", idKEVD03, kevd03JSON)
	api.RespondTicketKey("OPS-42", drillTicketJSON)
	api.Respond("PUT "+evidenceURL+"/"+idKEVD03, http.StatusOK, one(kevd03JSON))
	if _, _, err := runCLI(t, `{"version": 6, "type": "DRILL", "ticketId": "OPS-42"}`, "kazan", "compliance", "evidence",
		"update", "KEVD-03"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + evidenceURL + "/" + idKEVD03).Body
	for _, s := range []string{`"type":"DRILL"`, `"ticketId":"` + idDrillTicket + `"`, `"pullRequestId":null`, `"version":6`} {
		if !strings.Contains(body, s) {
			t.Errorf("body lacks %s: %s", s, body)
		}
	}
	assertCalls(t, api, "GET /kazan/tickets", "GET "+evidenceURL, "GET "+evidenceURL+"/"+idKEVD03,
		"PUT "+evidenceURL+"/"+idKEVD03)
}

// A key that resolves to the ticket the item already cites changes nothing, so nothing is sent.
func TestEvidenceUpdateSameDrillTicketByKeySendsNothing(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, evidenceURL, "KEVD-09", idKEVD09, kevd09JSON)
	api.RespondTicketKey("OPS-42", drillTicketJSON)
	out, _, err := runCLI(t, `{"version": 1, "ticketId": "OPS-42"}`, "kazan", "compliance", "evidence", "update", "KEVD-09")
	if err != nil || !strings.Contains(out, "Nothing to update") {
		t.Fatalf("out %q err %v", out, err)
	}
}

func TestEvidenceUpdateDrillRefusalNamesTheTicketKeyGiven(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, evidenceURL, "KEVD-03", idKEVD03, kevd03JSON)
	api.RespondTicketKey("OPS-43", `{"data":{"id":"`+idFeatureTicket+`","key":"OPS-43","type":"FEATURE"}}`)
	api.Respond("PUT "+evidenceURL+"/"+idKEVD03, http.StatusUnprocessableEntity, drillRefusal)
	_, _, err := runCLI(t, `{"version": 6, "type": "DRILL", "ticketId": "OPS-43"}`, "kazan", "compliance", "evidence",
		"update", "KEVD-03")
	if err == nil || !strings.Contains(err.Error(), "ticket OPS-43 cannot be cited as DRILL evidence") ||
		!strings.Contains(err.Error(), "KAZ_VAL_087") {
		t.Fatalf("err = %v", err)
	}
}

func TestEvidenceGetNamesTheDrillTicket(t *testing.T) {
	api := newAPI(t)
	serveItem(api, evidenceURL, "KEVD-09", idKEVD09, kevd09JSON)
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "get", "KEVD-09")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Type:         DRILL\n") || !strings.Contains(out, "Drill ticket: OPS-42 Restore drill December\n") {
		t.Errorf("out =\n%s", out)
	}
}

func TestEvidenceListFiltersByTheDrillType(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+evidenceURL+"?type=DRILL", http.StatusOK, data(kevd09JSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "list", "--type", "drill")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "KEVD-09  DRILL ") {
		t.Errorf("out =\n%s", out)
	}
}

// A DRILL row cites its ticket by key like a TICKET row, and a ticket of another type fails the
// dry run before any write.
func TestEvidenceImportDrillRowsNeedADrillTicket(t *testing.T) {
	api := evidenceImportAPI(t)
	api.RespondTicketKey("OPS-42", drillTicketJSON)
	path := writeFile(t, "evidence.csv", evidenceHeader+
		"BW-30,Restore drill December,,DRILL,OPS-42,2026-12-05,,,\n"+
		"BW-31,Access review as a drill,,DRILL,OPS-7,2026-07-03,,,\n")
	_, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "import", path, "--dry-run")
	if err == nil || !strings.Contains(err.Error(), "1 problem(s)") ||
		!strings.Contains(err.Error(), "line 3: BW-31: ticket OPS-7 is not a DRILL ticket; cite it with type TICKET") {
		t.Fatalf("err = %v", err)
	}
	assertOnlyReads(t, api.Calls())

	api = evidenceImportAPI(t)
	api.RespondTicketKey("OPS-42", drillTicketJSON)
	path = writeFile(t, "evidence.csv", evidenceHeader+"BW-30,Restore drill December,,DRILL,OPS-42,2026-12-05,,,\n")
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "import", path, "--dry-run")
	if err != nil || !strings.Contains(out, "create    BW-30 → new \"Restore drill December\"\n") {
		t.Fatalf("out %q err %v", out, err)
	}
}
