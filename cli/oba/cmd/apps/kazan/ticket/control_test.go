package ticket

import (
	"errors"
	"net/http"
	"net/url"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/ticket"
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

func TestUpdateWithControlSendsOnlyTheControl(t *testing.T) {
	api := newTicketAPI(t)
	serveControl(api)
	api.Respond("PUT /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK,
		`{"data":`+ticketJSON(idT42, "OPS-42", "Login crash", idOps, "OPS")+`}`)
	if _, _, err := runCLI(t, "", "kazan", "ticket", "update", "OPS-42", "--control", "KCTL-01"); err != nil {
		t.Fatal(err)
	}
	got := bodyOf(t, api, "PUT /kazan/boards/"+idOps+"/tickets/"+idT42)
	if len(got) != 1 || got["controlId"] != idKCTL01 {
		t.Errorf("body = %v", got)
	}
}

func TestUpdateWithClearControlSendsOnlyTheClear(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("PUT /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK,
		`{"data":`+ticketJSON(idT42, "OPS-42", "Login crash", idOps, "OPS")+`}`)
	if _, _, err := runCLI(t, "", "kazan", "ticket", "update", "OPS-42", "--clear-control"); err != nil {
		t.Fatal(err)
	}
	got := bodyOf(t, api, "PUT /kazan/boards/"+idOps+"/tickets/"+idT42)
	if len(got) != 1 || got["clearControl"] != true {
		t.Errorf("body = %v", got)
	}
	for _, call := range api.Calls() {
		if strings.Contains(call, "/compliance/") {
			t.Errorf("looked up a control: %v", call)
		}
	}
}

func TestUpdateWithoutControlFlagsSendsNoControlField(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("PUT /kazan/boards/"+idOps+"/tickets/"+idT42, http.StatusOK,
		`{"data":`+ticketJSON(idT42, "OPS-42", "Crash", idOps, "OPS")+`}`)
	if _, _, err := runCLI(t, "", "kazan", "ticket", "update", "OPS-42", "--title", "Crash"); err != nil {
		t.Fatal(err)
	}
	got := bodyOf(t, api, "PUT /kazan/boards/"+idOps+"/tickets/"+idT42)
	if _, ok := got["controlId"]; ok {
		t.Errorf("body = %v", got)
	}
	if _, ok := got["clearControl"]; ok {
		t.Errorf("body = %v", got)
	}
}

func TestUpdateRefusesAnEmptyControlOrBothControlFlags(t *testing.T) {
	cases := []struct {
		args []string
		want error
	}{
		{[]string{"--control", ""}, ticket.ErrEmptyControl},
		{[]string{"--control", "KCTL-01", "--clear-control"}, ticket.ErrControlAndClear},
	}
	for _, tc := range cases {
		api := newTicketAPI(t)
		args := append([]string{"kazan", "ticket", "update", "OPS-42"}, tc.args...)
		_, _, err := runCLI(t, "", args...)
		if !errors.Is(err, tc.want) {
			t.Errorf("%v: err = %v", tc.args, err)
		}
		if calls := api.Calls(); len(calls) != 0 {
			t.Errorf("%v: calls = %v", tc.args, calls)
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
