package outreach

import (
	"errors"
	"fmt"
	"net/http"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// DeleteTargets reads every outreach before anything is deleted, so that the question names each
// one and an unknown id stops the run before the first deletion. Any status may be deleted; the
// API keeps the role rule. A failed read names the id, since several may be given, and keeps the
// API's status so that the exit code still tells an unknown id (2) from a refused role (3).
func DeleteTargets(c *client.Client, outreachIDs []string) ([]client.Outreach, error) {
	targets := make([]client.Outreach, 0, len(outreachIDs))
	for _, id := range outreachIDs {
		o, err := c.GetOutreach(id)
		if err != nil {
			return nil, readError(id, err)
		}
		targets = append(targets, o)
	}
	return targets, nil
}

func readError(outreachID string, err error) error {
	var apiErr *client.APIError
	if errors.As(err, &apiErr) && apiErr.Status == http.StatusNotFound {
		return &client.APIError{Status: http.StatusNotFound,
			Message: fmt.Sprintf("outreach %s not found in this organization", guardrail.OneLine(outreachID))}
	}
	return fmt.Errorf("outreach %s: %w", guardrail.OneLine(outreachID), err)
}

// Delete deletes one outreach for good with its test sends, mail and attachments.
func Delete(c *client.Client, outreachID string) error {
	return c.DeleteOutreach(outreachID)
}

// DeleteQuestion is the question asked once before a delete. A deleted outreach cannot be
// restored, and a SENT one takes the record of a mail that went out with it, so the question
// names each outreach by title, status, contact and the address or phone it went to.
func DeleteQuestion(targets []client.Outreach) string {
	question := fmt.Sprintf("Delete %d outreach(es) for good, with their test sends, mail and attachments?", len(targets))
	for _, o := range targets {
		question += "\n  " + describe(o)
	}
	return question
}

// DeletedLine is the line printed after each deletion.
func DeletedLine(o client.Outreach) string {
	return "Deleted outreach " + describe(o)
}

func describe(o client.Outreach) string {
	contact := "-"
	if o.Contact != nil {
		contact = orDash(o.Contact.Name)
	}
	return fmt.Sprintf("%s (%s, %s, %s, to %s)", o.ID, orDash(o.Title), o.Status, contact, optional(o.SentTo))
}
