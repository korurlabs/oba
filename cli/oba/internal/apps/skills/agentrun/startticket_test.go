package agentrun

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"reflect"
	"sync/atomic"
	"testing"

	skillsclient "github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const (
	dutyRunID       = "0d000000-0000-4000-8000-000000000002"
	startedTicketID = "0d000000-0000-4000-8000-000000000003"
)

// TestStartTicket checks that one call sends the ticket's id to the duty run and nothing else, and
// that the answer of a started ticket, which carries no data, is a success with a nil result.
func TestStartTicket(t *testing.T) {
	api, calls := journalAPI(t, http.StatusCreated, `{"success":true,"data":null}`)
	data, err := StartTicket(t.Context(), api, dutyRunID, startedTicketID)
	if err != nil {
		t.Fatal(err)
	}
	want := []string{"POST /skills/delivery/agent-runs/" + dutyRunID + "/ticket-starts " +
		`{"ticketId":"` + startedTicketID + `"}`}
	if !reflect.DeepEqual(*calls, want) {
		t.Errorf("got the calls %q, want %q", *calls, want)
	}
	if data != nil {
		t.Errorf("got the data %q, want none", data)
	}
}

// TestStartTicketRefused checks that a refusal keeps its status and code, from which a session tells
// a refused ticket from a duty run that must stop, and that no refused call is repeated.
func TestStartTicketRefused(t *testing.T) {
	for name, tc := range map[string]struct {
		status int
		code   string
	}{
		"token refused":       {http.StatusUnauthorized, "KAY_SEC_003"},
		"run of another":      {http.StatusForbidden, "KAY_AGW_001"},
		"run not found":       {http.StatusNotFound, "KAY_AGW_012"},
		"duty stopped":        {http.StatusConflict, "KAY_AGW_054"},
		"no start left":       {http.StatusConflict, "KAY_DTY_009"},
		"agent not startable": {http.StatusUnprocessableEntity, "KAY_AGW_011"},
		"too many requests":   {http.StatusTooManyRequests, "GEN_API_004"},
		"unexpected error":    {http.StatusInternalServerError, "TEST_500"},
	} {
		t.Run(name, func(t *testing.T) {
			api, calls := journalAPI(t, tc.status, `{"success":false,"error":{"code":"`+tc.code+`","message":"Refused."}}`)
			_, err := StartTicket(t.Context(), api, dutyRunID, startedTicketID)
			var refused *client.APIError
			if !errors.As(err, &refused) || refused.Status != tc.status || refused.Code != tc.code {
				t.Fatalf("got %v, want %d %s", err, tc.status, tc.code)
			}
			if len(*calls) != 1 {
				t.Errorf("got %d calls, want 1", len(*calls))
			}
		})
	}
}

// TestStartTicketLostAnswer checks that a call whose answer never came is not repeated, since the
// ticket may be started already, and that its error is not taken for a refusal by the API.
func TestStartTicketLostAnswer(t *testing.T) {
	var calls atomic.Int32
	server := httptest.NewServer(http.HandlerFunc(func(http.ResponseWriter, *http.Request) {
		calls.Add(1)
		panic(http.ErrAbortHandler)
	}))
	t.Cleanup(server.Close)
	api := skillsclient.New(server.URL, "", func(context.Context) (string, error) { return "kyt_test", nil })
	_, err := StartTicket(t.Context(), api, dutyRunID, startedTicketID)
	if err == nil {
		t.Fatal("want an error")
	}
	var refused *client.APIError
	if errors.As(err, &refused) {
		t.Errorf("got the refusal %v, want the failed connection", err)
	}
	if got := calls.Load(); got != 1 {
		t.Errorf("got %d calls, want 1", got)
	}
}
