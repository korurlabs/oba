package agentrun

import (
	"context"
	"encoding/json"

	skillsclient "github.com/korurlabs/oba-cli/internal/apps/skills/client"
)

// ticketStartRequest is the body of a ticket start: the id of the ticket, not its key.
type ticketStartRequest struct {
	TicketID string `json:"ticketId"`
}

// StartTicket asks Skills to start work on a ticket the agent made during its running duty run runID:
// Skills puts the agent on the ticket and queues a plan run for it. The API answers a started ticket
// without data, so the result is nil, which --json prints as null. The call is never repeated: after
// a lost answer the ticket may be started already, and Skills then refuses the repeat, with
// KAY_DTY_012, or with KAY_DTY_009 when the first call used the duty's last start of the week. The
// caller would see a refusal for a ticket that was started.
func StartTicket(ctx context.Context, api *skillsclient.Client, runID, ticketID string) (json.RawMessage, error) {
	data, err := api.AgentRunAction(ctx, runID, "ticket-starts", ticketStartRequest{TicketID: ticketID})
	if err != nil {
		return nil, refusal(err)
	}
	return data, nil
}
