package compliance

import (
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"net/url"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// evidenceTicketField carries the ticket a TICKET or DRILL evidence item cites. The API takes only
// an id there; the CLI also takes the ticket's key, such as OPS-42, and sends the id it stands for.
const evidenceTicketField = "ticketId"

// resolveEvidenceTicket replaces a ticket key given in ticketId with the id of the one ticket that
// has exactly that key, so that the API, which reads only ids, gets the ticket the user named. An
// id, null or a value that is not a string goes to the API as it is. It returns the key it
// resolved, empty when it resolved none.
func resolveEvidenceTicket(c *client.Client, given map[string]json.RawMessage) (string, error) {
	raw, ok := given[evidenceTicketField]
	if !ok {
		return "", nil
	}
	var ref string
	if json.Unmarshal(raw, &ref) != nil {
		return "", nil
	}
	ref = strings.TrimSpace(ref)
	if ref == "" || userinput.IsID(ref) {
		return "", nil
	}
	key, ok := evidenceTicketKey(ref)
	if !ok {
		return "", fmt.Errorf("%s %q is neither a ticket key, such as OPS-42, nor a ticket id", evidenceTicketField, guardrail.OneLine(ref))
	}
	t, err := findEvidenceTicket(c, key)
	if err != nil {
		return "", err
	}
	id, err := json.Marshal(t.ID)
	if err != nil {
		return "", fmt.Errorf("failed to encode the id of ticket %s: %w", key, err)
	}
	given[evidenceTicketField] = id
	return key, nil
}

// findEvidenceTicket reads the one ticket with exactly key through the key filter of the ticket
// list, out of --json. The API lists only the tickets of the boards the user is on, so no match is
// a 404 (exit 2), which also stands for a ticket the user cannot read; several are refused with
// their ids, never one picked.
func findEvidenceTicket(c *client.Client, key string) (client.Ticket, error) {
	found, err := c.Unrecorded().ListTickets(url.Values{"key": {key}})
	if err != nil {
		return client.Ticket{}, err
	}
	switch len(found) {
	case 1:
		return found[0], nil
	case 0:
		return client.Ticket{}, &client.APIError{
			Status:  http.StatusNotFound,
			Code:    client.CodeTicketNotFound,
			Message: fmt.Sprintf("ticket %s not found in this organization", key),
		}
	default:
		lines := make([]string, len(found))
		for i, t := range found {
			lines[i] = fmt.Sprintf("  %s  %s", t.ID, guardrail.OneLine(t.Key))
		}
		return client.Ticket{}, fmt.Errorf("%d tickets have the key %s; pass the id in %s instead:\n%s",
			len(found), key, evidenceTicketField, strings.Join(lines, "\n"))
	}
}

// drillTicketError is the API's refusal of DRILL evidence whose ticket is not a drill ticket the
// user can cite. It names the ticket and what the type needs, and unwraps to the API error, so the
// exit status stays the one of every API error.
type drillTicketError struct {
	ticket string
	err    *client.APIError
}

func (e *drillTicketError) Error() string {
	subject := "the ticket"
	if e.ticket != "" {
		subject = "ticket " + e.ticket
	}
	return fmt.Sprintf("%s cannot be cited as DRILL evidence: DRILL evidence cites a ticket of type DRILL on a board "+
		"of this organization you can read; any other ticket is cited with type TICKET\n%s", subject, e.err.Error())
}

func (e *drillTicketError) Unwrap() error {
	return e.err
}

// explainDrillTicket turns the API's KAZ_VAL_086 into a message that names ticket, the key or id
// the user gave, and says what DRILL evidence needs; any other error is returned as it is.
func explainDrillTicket(err error, ticket string) error {
	var apiErr *client.APIError
	if !errors.As(err, &apiErr) || apiErr.Code != client.CodeComplianceEvidenceDrillTicketInvalid {
		return err
	}
	return &drillTicketError{ticket: guardrail.OneLine(ticket), err: apiErr}
}

// givenTicketRef is the ticket ticketId names as the user gave it, a key or an id, for an error
// message; empty when it holds no string.
func givenTicketRef(given map[string]json.RawMessage, resolvedKey string) string {
	if resolvedKey != "" {
		return resolvedKey
	}
	return strings.TrimSpace(givenString(given, evidenceTicketField))
}
