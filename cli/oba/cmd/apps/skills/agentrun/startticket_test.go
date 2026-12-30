package agentrun

import (
	"errors"
	"net/http"
	"reflect"
	"slices"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
)

const (
	ticketStartsPath = runsPath + "/" + idRun + "/ticket-starts"
	idBoard          = "0c000000-0000-4000-8000-000000000001"
	idAgent          = "0a000000-0000-4000-8000-000000000001"
	idOrganization   = "0e000000-0000-4000-8000-000000000001"
)

// startTicketArgs is a complete start-ticket call.
var startTicketArgs = []string{"agent-run", "start-ticket", "--id", idRun, "--ticket", idTicket}

// TestStartTicketSendsTheTicket checks that start-ticket sends the ticket's id in one request with
// the machine token and no organization, confirms the start and prints null with --json.
func TestStartTicketSendsTheTicket(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+ticketStartsPath, http.StatusCreated, `{"success":true,"data":null}`)
	flush := captureJSON(t)

	out, errOut, err := run(t, startTicketArgs...)
	if err != nil {
		t.Fatal(err)
	}
	if want := "Work on ticket " + idTicket + " started; its plan run is queued.\n"; out != want || errOut != "" {
		t.Errorf("stdout %q, stderr %q, want %q alone", out, errOut, want)
	}
	if got := strings.TrimSpace(flush()); got != "null" {
		t.Errorf("--json = %q, want null", got)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"POST " + ticketStartsPath}) {
		t.Fatalf("calls = %v, want one ticket start", calls)
	}
	req := api.Request("POST " + ticketStartsPath)
	if want := `{"ticketId":"` + idTicket + `"}`; req.Body != want {
		t.Errorf("body = %s, want %s", req.Body, want)
	}
	if req.Auth != "Bearer "+machineToken || req.Org != "" {
		t.Errorf("sent Authorization %q and organization %q", req.Auth, req.Org)
	}
}

// TestStartTicketNeedsEveryFlag checks that start-ticket without one of its flags, or with a blank
// value for it, names that flag and calls nothing.
func TestStartTicketNeedsEveryFlag(t *testing.T) {
	for _, flag := range []string{"--id", "--ticket"} {
		t.Run(flag, func(t *testing.T) {
			at := slices.Index(startTicketArgs, flag)
			blank := slices.Clone(startTicketArgs)
			blank[at+1] = " "
			for name, args := range map[string][]string{
				"missing": slices.Delete(slices.Clone(startTicketArgs), at, at+2),
				"blank":   blank,
			} {
				t.Run(name, func(t *testing.T) {
					api := newAPI(t)
					out, errOut, err := run(t, args...)
					assertRefusedLocally(t, api, out, errOut, err, flag+" is required")
				})
			}
		})
	}
}

// TestStartTicketRefusesAKey checks that a ticket key, which the machine token cannot resolve, is
// refused before any call and is not repeated in the message.
func TestStartTicketRefusesAKey(t *testing.T) {
	api := newAPI(t)
	out, errOut, err := run(t, "agent-run", "start-ticket", "--id", idRun, "--ticket", "OPS-12")
	assertRefusedLocally(t, api, out, errOut, err, "--ticket must be the ticket's id (a UUID), not its key")
}

// TestStartTicketExitsOneOnEveryRefusal checks that every refusal by the API exits 1, also a 403, a
// 404 and an agent work conflict, for which the other run commands exit 3, 2 and 4. The session
// reads the code from stderr, so the refusal stands there once, with its error values. The returned
// error is the bare exit status, for which the root command prints nothing.
func TestStartTicketExitsOneOnEveryRefusal(t *testing.T) {
	for code, tc := range map[string]struct {
		status int
		values string
		lines  string
	}{
		// The duty run itself must stop.
		"KAY_AGW_001": {http.StatusForbidden, `{"runId":"` + idRun + `"}`, "  runId: " + idRun + "\n"},
		"KAY_AGW_012": {http.StatusNotFound, `{"runId":"` + idRun + `"}`, "  runId: " + idRun + "\n"},
		"KAY_AGW_019": {http.StatusConflict, `{"state":"CANCELLED","runId":"` + idRun + `"}`,
			"  runId: " + idRun + "\n  state: CANCELLED\n"},
		"KAY_AGW_053": {http.StatusConflict, `{}`, ""},
		"KAY_AGW_054": {http.StatusConflict, `{}`, ""},
		// The ticket was refused.
		"KAY_DTY_009": {http.StatusConflict, `{}`, ""},
		"KAY_DTY_010": {http.StatusConflict, `{}`, ""},
		"KAY_DTY_011": {http.StatusConflict, `{}`, ""},
		"KAY_DTY_012": {http.StatusConflict, `{}`, ""},
		"KAY_AGW_011": {http.StatusUnprocessableEntity, `{"ticketId":"` + idTicket + `","agentUserId":"` + idAgent + `"}`,
			"  agentUserId: " + idAgent + "\n  ticketId: " + idTicket + "\n"},
		"KAY_AGW_016": {http.StatusConflict, `{"ticketId":"` + idTicket + `"}`, "  ticketId: " + idTicket + "\n"},
		"KAY_AGW_039": {http.StatusNotFound, `{}`, ""},
		"KAZ_NOT_002": {http.StatusNotFound, `{"userId":"` + idAgent + `","boardId":"` + idBoard + `"}`,
			"  boardId: " + idBoard + "\n  userId: " + idAgent + "\n"},
		"KAZ_SEC_002": {http.StatusForbidden, `{"userId":"` + idAgent + `","boardId":"` + idBoard + `"}`,
			"  boardId: " + idBoard + "\n  userId: " + idAgent + "\n"},
		"APP_VAL_002": {http.StatusUnprocessableEntity,
			`{"UserId":"` + idAgent + `","OrganizationId":"` + idOrganization + `","App":"KAZAN"}`,
			"  App: KAZAN\n  OrganizationId: " + idOrganization + "\n  UserId: " + idAgent + "\n"},
		"GEN_API_004": {http.StatusTooManyRequests, `{}`, ""},
		// The answer says nothing about the ticket.
		"GEN_API_001": {http.StatusBadRequest, `{"runId":"Invalid value"}`, "  runId: Invalid value\n"},
		"GEN_SEC_002": {http.StatusForbidden, `{}`, ""},
		"ORG_SEC_001": {http.StatusForbidden, `{}`, ""},
		"ORG_SEC_003": {http.StatusForbidden, `{}`, ""},
		"ORG_SEC_005": {http.StatusForbidden, `{}`, ""},
		"APP_SEC_001": {http.StatusForbidden, `{}`, ""},
		"GEN_INT_001": {http.StatusInternalServerError, `{}`, ""},
	} {
		t.Run(code, func(t *testing.T) {
			api := newAPI(t)
			api.Respond("POST "+ticketStartsPath, tc.status,
				`{"success":false,"error":{"code":"`+code+`","message":"The call was refused.","errorValues":`+tc.values+`}}`)

			out, errOut, err := run(t, startTicketArgs...)
			if err == nil || err.Error() != "exit status 1" || exitCode(err) != 1 {
				t.Errorf("got error %v, exit %d, want exit status 1", err, exitCode(err))
			}
			if want := "Error: " + code + ": The call was refused.\n" + tc.lines; out != "" || errOut != want {
				t.Errorf("stdout %q, stderr %q, want %q on stderr alone", out, errOut, want)
			}
			if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"POST " + ticketStartsPath}) {
				t.Errorf("calls = %v, want one ticket start", calls)
			}
		})
	}
}

// TestStartTicketRefusedMachineToken checks that a refused machine token exits 1 like every other
// refusal and that stderr names the token, which 'oba login' cannot replace.
func TestStartTicketRefusedMachineToken(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+ticketStartsPath, http.StatusUnauthorized, refusedJSON)

	out, errOut, err := run(t, startTicketArgs...)
	if err == nil || err.Error() != "exit status 1" || exitCode(err) != 1 {
		t.Errorf("got error %v, exit %d, want exit status 1", err, exitCode(err))
	}
	want := "Error: KAY_SEC_003: Skills refused the machine token: it is unknown, revoked or expired, or its machine is " +
		"retired; set the token of a machine registered for the agent in SKILLS_RECORDER_TOKEN or in your Kagi personal " +
		"environment\n"
	if out != "" || errOut != want {
		t.Errorf("stdout %q, stderr %q, want %q on stderr alone", out, errOut, want)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"POST " + ticketStartsPath}) {
		t.Errorf("calls = %v, want one ticket start", calls)
	}
}

// TestStartTicketReturnsAFailedConnection checks that a connection that breaks before an answer is
// returned as it is and exits 1. The command prints nothing, because the root command prints the
// error, and it does not repeat the call, since the ticket may be started already.
func TestStartTicketReturnsAFailedConnection(t *testing.T) {
	api := newAPI(t)
	api.Handle("POST "+ticketStartsPath, func(http.ResponseWriter, *http.Request) {
		panic(http.ErrAbortHandler)
	})

	out, errOut, err := run(t, startTicketArgs...)
	if err == nil {
		t.Fatal("want an error")
	}
	var ended *exitcode.Error
	var refused *client.APIError
	if errors.As(err, &ended) || errors.As(err, &refused) {
		t.Errorf("got %T %v, want the error of the connection", err, err)
	}
	if code := exitCode(err); code != 1 {
		t.Errorf("exit %d, want 1", code)
	}
	if out != "" || errOut != "" {
		t.Errorf("stdout %q, stderr %q, want nothing", out, errOut)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"POST " + ticketStartsPath}) {
		t.Errorf("calls = %v, want one ticket start", calls)
	}
}

// TestStartTicketHelpNamesTheCodesThatStopTheRun checks that the help names the five codes that mean
// that the duty run itself must stop: the exit status is the same for every refusal, so a session
// has only the code to tell them apart.
func TestStartTicketHelpNamesTheCodesThatStopTheRun(t *testing.T) {
	out, _, err := run(t, "agent-run", "start-ticket", "--help")
	if err != nil {
		t.Fatal(err)
	}
	want := "KAY_AGW_001, KAY_AGW_012, KAY_AGW_019, KAY_AGW_053 and KAY_AGW_054 mean that the duty run itself must stop."
	if !strings.Contains(out, want) {
		t.Errorf("help = %q, want it to say %q", out, want)
	}
}
