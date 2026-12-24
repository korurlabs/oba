package ticket

import (
	"net/http"
	"net/url"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const idKCTL01 = "0f000000-0000-4000-8000-000000000001"

// controlKeyRoute is the exact key lookup of the control list that --control KEY reads.
func controlKeyRoute(key string) string {
	return "GET /kazan/compliance/controls?" + url.Values{"key": {key}}.Encode()
}

// serveControl answers the key lookup of KCTL-01 with that one control.
func serveControl(api *clitest.MockAPI) {
	api.Respond(controlKeyRoute("KCTL-01"), http.StatusOK,
		`{"data":[{"id":"`+idKCTL01+`","key":"KCTL-01","number":1,"name":"MFA enforced","outcome":"PASS","status":"DONE"}]}`)
}

func TestCreateWithControlSendsTheControlOfTheExactKey(t *testing.T) {
	api := newTicketAPI(t)
	serveControl(api)
	api.Respond("POST /kazan/boards/"+idOps+"/tickets", http.StatusCreated,
		`{"data":`+ticketJSON(idT43, "OPS-43", "Enforce MFA", idOps, "OPS")+`}`)
	_, _, err := createTicket(t, newTicket("Enforce MFA", ""), "--control", "KCTL-01")
	if err != nil {
		t.Fatal(err)
	}
	got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets")
	if got["controlId"] != idKCTL01 {
		t.Errorf("body = %v", got)
	}
}

func TestCreateWithUnknownControlCreatesNothing(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond(controlKeyRoute("KCTL-99"), http.StatusOK, `{"data":[]}`)
	_, _, err := createTicket(t, newTicket("Enforce MFA", ""), "--control", "KCTL-99")
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "control KCTL-99 not found in this organization") {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "POST") {
			t.Errorf("created: %v", call)
		}
	}
}

func TestCreateWithControlIDSendsItWithoutALookup(t *testing.T) {
	api := newTicketAPI(t)
	respondCreated(api)
	if _, _, err := createTicket(t, newTicket("Enforce MFA", `,"controlId":"`+idKCTL01+`"`)); err != nil {
		t.Fatal(err)
	}
	if got := bodyOf(t, api, "POST /kazan/boards/"+idOps+"/tickets"); got["controlId"] != idKCTL01 {
		t.Errorf("body = %v", got)
	}
}

func TestCreateRefusesControlFlagBesideItsKey(t *testing.T) {
	api := newTicketAPI(t)
	_, _, err := createTicket(t, newTicket("Enforce MFA", `,"controlId":"`+idKCTL01+`"`), "--control", "KCTL-01")
	if err == nil || err.Error() != "give the control either as --control or as controlId, not both" {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

// storedControl is the control summary of a ticket linked to KCTL-01.
const storedControl = `,"control":{"id":"` + idKCTL01 + `","key":"KCTL-01","name":"MFA enforced"}`

func TestUpdateWithControlSendsTheWholeTicketWithTheControl(t *testing.T) {
	api := updateDrillAPI(t, plainDetail(""))
	serveControl(api)
	if _, _, err := updateTicket(t, `{}`, "--control", "KCTL-01"); err != nil {
		t.Fatal(err)
	}
	got := sentBody(t, api)
	if len(got) != 22 || got["controlId"] != idKCTL01 || got["title"] != "Login crash" || got["version"] != float64(3) {
		t.Errorf("body = %v", got)
	}
}

func TestUpdateWithNullControlClearsItWithoutALookup(t *testing.T) {
	api := updateDrillAPI(t, plainDetail(storedControl))
	if _, _, err := updateTicket(t, `{"controlId": null}`); err != nil {
		t.Fatal(err)
	}
	if got := sentBody(t, api); got["controlId"] != nil {
		t.Errorf("body = %v", got)
	}
	for _, call := range api.Calls() {
		if strings.Contains(call, "/compliance/") {
			t.Errorf("looked up a control: %v", call)
		}
	}
}

func TestUpdateWithoutControlKeepsTheStoredControl(t *testing.T) {
	api := updateDrillAPI(t, plainDetail(storedControl))
	if _, _, err := updateTicket(t, `{"title": "Crash"}`); err != nil {
		t.Fatal(err)
	}
	if got := sentBody(t, api); got["controlId"] != idKCTL01 || got["title"] != "Crash" {
		t.Errorf("body = %v", got)
	}
}

func TestUpdateRefusesAnEmptyControlOrTheControlTwice(t *testing.T) {
	cases := []struct {
		object string
		flags  []string
		want   string
	}{
		{`{}`, []string{"--control", ""}, `--control is empty; give a value, or clear the control with "controlId": null`},
		{`{"controlId": null}`, []string{"--control", "KCTL-01"}, "give the control either as --control or as controlId, not both"},
	}
	for _, tc := range cases {
		api := newTicketAPI(t)
		_, _, err := updateTicket(t, tc.object, tc.flags...)
		if err == nil || err.Error() != tc.want {
			t.Errorf("%v: err = %v", tc.flags, err)
		}
		if calls := api.Calls(); len(calls) != 0 {
			t.Errorf("%v: calls = %v", tc.flags, calls)
		}
	}
}

func TestListWithControlListsItsTicketsOnTheBoard(t *testing.T) {
	api := newTicketAPI(t)
	serveControl(api)
	var query string
	captureQuery(api, "GET /kazan/tickets",
		`{"data":[`+ticketJSON(idT42, "OPS-42", "Login crash", idOps, "OPS")+`]}`, &query)
	out, _, err := runCLI(t, "", "kazan", "ticket", "list", "--control", "KCTL-01")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(out, "Control: KCTL-01 MFA enforced\n\n") || !strings.Contains(out, "OPS-42") {
		t.Errorf("out =\n%s", out)
	}
	if !strings.Contains(query, "controlId="+idKCTL01) || !strings.Contains(query, "boardIds="+idOps) {
		t.Errorf("query = %s", query)
	}
}

func TestAllWithControlFiltersByTheControl(t *testing.T) {
	api := newTicketAPI(t)
	serveControl(api)
	var query string
	captureQuery(api, "GET /kazan/tickets", `{"data":[]}`, &query)
	if _, _, err := runCLI(t, "", "kazan", "ticket", "all", "--control", "KCTL-01"); err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(query, "controlId="+idKCTL01) {
		t.Errorf("query = %s", query)
	}
}

func TestGetShowsTheControl(t *testing.T) {
	api := newTicketAPI(t)
	withControl := strings.TrimSuffix(ticketJSON(idT42, "OPS-42", "Login crash", idOps, "OPS"), "}") +
		`,"control":{"id":"` + idKCTL01 + `","key":"KCTL-01","name":"MFA enforced","outcome":"PASS"}}`
	api.Respond("GET /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK, `{"data":`+withControl+`}`)
	out, _, err := runCLI(t, "", "kazan", "ticket", "get", "OPS-42")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Control:  KCTL-01 MFA enforced (id "+idKCTL01+", PASS)\n") {
		t.Errorf("out =\n%s", out)
	}
}
