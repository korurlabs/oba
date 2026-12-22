package client

import (
	"encoding/json"
	"fmt"
	"net/http"
	"net/url"
)

// ticketsPath is the collection of the tickets of every board the user is a member of.
const ticketsPath = kazanPath + "/tickets"

func boardTicketsPath(boardID string) string {
	return boardPath(boardID) + "/tickets"
}

func boardTicketPath(boardID, ticketID string) string {
	return boardTicketsPath(boardID) + "/" + url.PathEscape(ticketID)
}

func withQuery(path string, query url.Values) string {
	if len(query) == 0 {
		return path
	}
	return path + "?" + query.Encode()
}

// ListBoardTickets reads the tickets of board boardID that query selects. The API needs a
// sprintId or a backlogId and answers with the whole list, not pages.
func (c *Client) ListBoardTickets(boardID string, query url.Values) ([]Ticket, error) {
	body, err := c.Get(withQuery(boardTicketsPath(boardID), query))
	if err != nil {
		return nil, err
	}
	return parseData[[]Ticket](body, "the tickets")
}

// ListTickets reads the tickets that query selects on every board the user is a member of, or
// on the boards its boardIds name. The API answers with the whole list, not pages.
func (c *Client) ListTickets(query url.Values) ([]Ticket, error) {
	body, err := c.Get(withQuery(ticketsPath, query))
	if err != nil {
		return nil, err
	}
	return parseData[[]Ticket](body, "the tickets")
}

// CodeTicketNotFound is the API's code for a ticket that is missing, deleted or on a board the
// user is not a member of.
const CodeTicketNotFound = "KAZ_NOT_004"

// FindTicketByKey reads the ticket with the exact key, such as OPS-42, through the key filter of
// the ticket list; the API ignores case and lists sub-tickets too. The API searches only the
// boards the user is a member of, so no match is a 404 APIError with the API's not-found code,
// which also means no access, and exits 2. More than one match is refused as ambiguous. The
// ticket, not the list, is recorded for --json.
func (c *Client) FindTicketByKey(key string) (Ticket, error) {
	query := url.Values{"key": {key}}
	body, err := c.exchange(http.MethodGet, withQuery(ticketsPath, query), nil, contentTypeJSON, true)
	if err != nil {
		return Ticket{}, err
	}
	items, err := parseData[[]json.RawMessage](body, fmt.Sprintf("ticket %s", key))
	if err != nil {
		return Ticket{}, err
	}
	switch len(items) {
	case 0:
		return Ticket{}, &APIError{
			Status:  http.StatusNotFound,
			Code:    CodeTicketNotFound,
			Message: "Ticket not found.",
		}
	case 1:
	default:
		return Ticket{}, fmt.Errorf("key %s matches %d tickets; name the ticket by its id", key, len(items))
	}
	item := append(append([]byte(`{"data":`), items[0]...), '}')
	c.record(http.MethodGet, item)
	return parseData[Ticket](item, fmt.Sprintf("ticket %s", key))
}

// GetTicket reads ticket ticketID of board boardID with all its fields.
func (c *Client) GetTicket(boardID, ticketID string) (TicketDetail, error) {
	body, err := c.Get(boardTicketPath(boardID, ticketID))
	if err != nil {
		return TicketDetail{}, err
	}
	return parseData[TicketDetail](body, fmt.Sprintf("ticket %s", ticketID))
}

// CodeTicketNotExpiration is the API's code for reminders asked of a ticket that is not an
// EXPIRATION ticket.
const CodeTicketNotExpiration = "KAZ_VAL_119"

// GetTicketExpirationReminders reads the sent and planned expiry reminders of EXPIRATION ticket
// ticketID of board boardID.
func (c *Client) GetTicketExpirationReminders(boardID, ticketID string) (TicketExpirationReminders, error) {
	body, err := c.Get(boardTicketPath(boardID, ticketID) + "/expiration-reminders")
	if err != nil {
		return TicketExpirationReminders{}, err
	}
	return parseData[TicketExpirationReminders](body, fmt.Sprintf("the reminders of ticket %s", ticketID))
}

// CreateTicket creates a ticket on board boardID and returns it as the API sent it and read.
func (c *Client) CreateTicket(boardID string, req map[string]json.RawMessage) (Ticket, json.RawMessage, error) {
	body, err := c.Post(boardTicketsPath(boardID), req)
	if err != nil {
		return Ticket{}, nil, err
	}
	var resp APIResponse[json.RawMessage]
	if err := json.Unmarshal(body, &resp); err != nil {
		return Ticket{}, nil, fmt.Errorf("the ticket was created, but the response could not be read: %w", err)
	}
	var created Ticket
	if err := json.Unmarshal(resp.Data, &created); err != nil {
		return Ticket{}, nil, fmt.Errorf("the ticket was created, but the response could not be read: %w", err)
	}
	return created, resp.Data, nil
}

// UpdateTicket replaces ticket ticketID with the whole ticket in body, every field of the update
// request with the version it is based on, and returns the ticket. The body is built from the
// live update schema, so it is a map of the request's field names.
func (c *Client) UpdateTicket(boardID, ticketID string, body map[string]json.RawMessage) (Ticket, error) {
	resp, err := c.Put(boardTicketPath(boardID, ticketID), body)
	if err != nil {
		return Ticket{}, err
	}
	return parseData[Ticket](resp, "the updated ticket")
}

// UpdateTicketStatus changes only the status of ticket ticketID and returns the ticket. It takes
// no version, so it never fails on an unrelated change saved meanwhile.
func (c *Client) UpdateTicketStatus(boardID, ticketID, status string) (Ticket, error) {
	resp, err := c.Put(boardTicketPath(boardID, ticketID)+"/status", ticketStatusRequest{Status: status})
	if err != nil {
		return Ticket{}, err
	}
	return parseData[Ticket](resp, "the updated ticket")
}

// DeleteTicket deletes ticket ticketID of board boardID; it can be restored.
func (c *Client) DeleteTicket(boardID, ticketID string) error {
	_, err := c.Delete(boardTicketPath(boardID, ticketID))
	return err
}

// RestoreTicket restores the deleted ticket ticketID of board boardID.
func (c *Client) RestoreTicket(boardID, ticketID string) error {
	_, err := c.Post(boardTicketPath(boardID, ticketID)+"/restore", nil)
	return err
}

// MoveTicket moves ticket ticketID to a sprint or the backlog of its own board.
func (c *Client) MoveTicket(boardID, ticketID string, req TicketMoveRequest) error {
	_, err := c.Post(boardTicketPath(boardID, ticketID)+"/move", req)
	return err
}

// BulkMoveTickets moves tickets to a sprint or the backlog of board boardID, the destination.
func (c *Client) BulkMoveTickets(boardID string, req TicketBulkMoveRequest) (TicketBulkMoveResult, error) {
	body, err := c.Post(boardTicketsPath(boardID)+"/bulk-move", req)
	if err != nil {
		return TicketBulkMoveResult{}, err
	}
	return parseData[TicketBulkMoveResult](body, "the result of the move")
}

// OrderTicket moves ticket ticketID to position order within its sprint or backlog.
func (c *Client) OrderTicket(boardID, ticketID string, order int) error {
	_, err := c.Put(boardTicketPath(boardID, ticketID)+"/order", ticketOrderRequest{Order: order})
	return err
}
