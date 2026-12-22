package ticket

import (
	"encoding/json"
	"errors"
	"net/http"
	"reflect"
	"strings"
	"testing"
	"time"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const remindersURL = ticketURL + "/expiration-reminders"

// expiringTicketKey serves the key lookup of OPS-42 as an EXPIRATION ticket.
func expiringTicketKey(api *clitest.MockAPI) {
	api.RespondTicketKey("OPS-42", `{"data":`+strings.Replace(
		ticketJSON(idT42, "OPS-42", "Renew TLS", idOps, "OPS"), `"type":"BUG"`, `"type":"EXPIRATION"`, 1)+`}`)
}

// local is the instant value as the CLI shows it in the viewer's zone with layout.
func local(t *testing.T, value, layout string) string {
	t.Helper()
	at, err := time.Parse(time.RFC3339, value)
	if err != nil {
		t.Fatal(err)
	}
	return at.Local().Format(layout)
}

func TestRemindersPrintsTheTables(t *testing.T) {
	const minutes = "2006-01-02 15:04"
	sent := `[{"recipientId":"u1","recipientFirstName":"Ada","recipientLastName":"Lovelace","leadDays":30,"expiresAt":"2099-03-31T21:59:59Z","sentAt":"2099-03-01T07:00:00Z"},` +
		`{"recipientId":"u2","recipientFirstName":null,"recipientLastName":null,"leadDays":0,"expiresAt":"2098-03-31T21:59:59Z","sentAt":"2098-04-01T07:00:00Z"}]`
	planned := `[{"leadDays":7,"dueAt":"2020-03-24T21:59:59Z","recipients":[{"userId":"u1","firstName":"Ada","lastName":"Lovelace"},` +
		`{"userId":"u3","firstName":null,"lastName":null}]},` +
		`{"leadDays":1,"dueAt":"2099-03-30T21:59:59Z","recipients":[{"userId":"u2","firstName":"Alan","lastName":null}]}]`
	tests := []struct {
		name, sent, planned string
		want, absent        []string
	}{
		{"empty", `[]`, `[]`, []string{"Sent\nNo reminders sent yet.\n\nPlanned\nNothing planned.\n"}, []string{"SENT AT", "DUE"}},
		{"sent only", sent, `[]`, []string{"SENT AT", "STEP", "RECIPIENT", "FOR EXPIRY",
			local(t, "2099-03-01T07:00:00Z", minutes), "30 days before", "Ada Lovelace",
			local(t, "2099-03-31T21:59:59Z", "2006-01-02 15:04 -07:00"),
			"expired", "u2", local(t, "2098-03-31T21:59:59Z", "2006-01-02 15:04 -07:00"),
			"\nPlanned\nNothing planned.\n"}, []string{"No reminders sent yet."}},
		{"planned, one past due", `[]`, planned, []string{"Sent\nNo reminders sent yet.\n", "DUE", "RECIPIENTS",
			"next run", "7 days before", "Ada Lovelace, u3", local(t, "2099-03-30T21:59:59Z", minutes),
			"1 day before", "Alan"}, []string{local(t, "2020-03-24T21:59:59Z", minutes), "Nothing planned."}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newTicketAPI(t)
			expiringTicketKey(api)
			api.Respond("GET "+remindersURL, http.StatusOK, `{"data":{"sent":`+tt.sent+`,"planned":`+tt.planned+`}}`)
			out, _, err := runCLI(t, "", "kazan", "ticket", "reminders", "OPS-42")
			if err != nil {
				t.Fatal(err)
			}
			for _, want := range tt.want {
				if !strings.Contains(out, want) {
					t.Errorf("out lacks %q:\n%s", want, out)
				}
			}
			for _, absent := range tt.absent {
				if strings.Contains(out, absent) {
					t.Errorf("out has %q:\n%s", absent, out)
				}
			}
			wantCalls := []string{"GET /kazan/boards", "GET /kazan/tickets", "GET " + remindersURL}
			if calls := api.Calls(); !reflect.DeepEqual(calls, wantCalls) {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestRemindersRowsAreInTheAPIOrder(t *testing.T) {
	api := newTicketAPI(t)
	expiringTicketKey(api)
	api.Respond("GET "+remindersURL, http.StatusOK, `{"data":{"sent":[`+
		`{"recipientId":"u1","recipientFirstName":"Newest","recipientLastName":null,"leadDays":7,"expiresAt":"2099-03-31T21:59:59Z","sentAt":"2099-03-24T07:00:00Z"},`+
		`{"recipientId":"u1","recipientFirstName":"Oldest","recipientLastName":null,"leadDays":30,"expiresAt":"2099-03-31T21:59:59Z","sentAt":"2099-03-01T07:00:00Z"}],"planned":[]}}`)
	out, _, err := runCLI(t, "", "kazan", "ticket", "reminders", "OPS-42")
	if err != nil {
		t.Fatal(err)
	}
	if strings.Index(out, "Newest") > strings.Index(out, "Oldest") {
		t.Errorf("out =\n%s", out)
	}
}

func TestRemindersOfAnotherTypeByKeyIsRefusedBeforeTheCall(t *testing.T) {
	api := newTicketAPI(t)
	_, _, err := runCLI(t, "", "kazan", "ticket", "reminders", "OPS-42")
	if err == nil || err.Error() != "ticket OPS-42 is a BUG; only an EXPIRATION ticket has reminders" {
		t.Fatalf("err = %v", err)
	}
	wantCalls := []string{"GET /kazan/boards", "GET /kazan/tickets"}
	if calls := api.Calls(); !reflect.DeepEqual(calls, wantCalls) {
		t.Errorf("calls = %v", calls)
	}
}

func TestRemindersOfAnotherTypeByIDExplainsTheAPIRefusal(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET "+remindersURL, http.StatusUnprocessableEntity,
		`{"error":{"code":"KAZ_VAL_119","message":"Only an Expiration ticket has expiry reminders."}}`)
	_, _, err := runCLI(t, "", "kazan", "ticket", "reminders", idT42)
	if err == nil || err.Error() != "ticket "+idT42+" is not an EXPIRATION ticket; only an EXPIRATION ticket has reminders" {
		t.Fatalf("err = %v", err)
	}
	var apiErr *client.APIError
	if !errors.As(err, &apiErr) || apiErr.Code != client.CodeTicketNotExpiration || client.ExitCode(err) != 1 {
		t.Errorf("err = %#v, exit %d", err, client.ExitCode(err))
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"GET " + remindersURL}) {
		t.Errorf("calls = %v", calls)
	}
}

func TestRemindersOfAMissingTicketExitsTwo(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("GET "+remindersURL, http.StatusNotFound, `{"error":{"code":"KAZ_NOT_004","message":"Ticket not found."}}`)
	_, _, err := runCLI(t, "", "kazan", "ticket", "reminders", idT42)
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "KAZ_NOT_004") {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
}

func TestRemindersJSONPrintsTheAPIData(t *testing.T) {
	api := newTicketAPI(t)
	expiringTicketKey(api)
	data := `{"sent":[{"recipientId":"u1","recipientFirstName":"Ada","recipientLastName":"Lovelace","leadDays":30,"expiresAt":"2099-03-31T21:59:59Z",` +
		`"sentAt":"2099-03-01T07:00:00Z"}],"planned":[{"leadDays":7,"dueAt":"2099-03-24T21:59:59Z",` +
		`"recipients":[{"userId":"u1","firstName":"Ada","lastName":"Lovelace"}]}]}`
	api.Respond("GET "+remindersURL, http.StatusOK, `{"data":`+data+`}`)
	buf := withJSON(t)
	if _, _, err := runCLI(t, "", "kazan", "ticket", "reminders", "OPS-42"); err != nil {
		t.Fatal(err)
	}
	var got, want any
	if err := json.Unmarshal([]byte(flush(t, buf)), &got); err != nil {
		t.Fatalf("%v: %s", err, buf.String())
	}
	if err := json.Unmarshal([]byte(data), &want); err != nil {
		t.Fatal(err)
	}
	if !reflect.DeepEqual(got, want) {
		t.Errorf("json = %s", buf.String())
	}
}

func TestRemindersNeedsATicket(t *testing.T) {
	api := newTicketAPI(t)
	_, _, err := runCLI(t, "", "kazan", "ticket", "reminders")
	if err == nil || !strings.Contains(err.Error(), "name the ticket") {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}
