package ticket

import (
	"errors"
	"fmt"
	"io"
	"strings"
	"text/tabwriter"
	"time"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// notExpirationRefusal is the API's refusal of the reminders of a ticket of another type, worded
// for the user. It unwraps to the API error, so the exit status stays the one of every API error.
type notExpirationRefusal struct {
	message string
	err     *client.APIError
}

func (e *notExpirationRefusal) Error() string { return e.message }

func (e *notExpirationRefusal) Unwrap() error { return e.err }

// Reminders reads the sent and planned expiry reminders of the ticket ref names. Only an
// EXPIRATION ticket has reminders: a ticket found by its key is refused before the call when it
// is of another type, and for an id, which is not read first, the API's refusal is explained.
func Reminders(c *client.Client, r *Resolver, ref string) (client.TicketExpirationReminders, error) {
	target, err := r.Ticket(ref)
	if err != nil {
		return client.TicketExpirationReminders{}, err
	}
	if target.Found != nil && target.Found.Type != typeExpiration {
		return client.TicketExpirationReminders{}, fmt.Errorf("ticket %s is a %s; only an EXPIRATION ticket has reminders",
			target.Label(), cell(target.Found.Type))
	}
	reminders, err := c.GetTicketExpirationReminders(target.BoardID, target.ID)
	if err != nil {
		var apiErr *client.APIError
		if errors.As(err, &apiErr) && apiErr.Code == client.CodeTicketNotExpiration {
			return client.TicketExpirationReminders{}, &notExpirationRefusal{err: apiErr,
				message: fmt.Sprintf("ticket %s is not an EXPIRATION ticket; only an EXPIRATION ticket has reminders", target.Label())}
		}
		return client.TicketExpirationReminders{}, fmt.Errorf("failed to get the reminders: %w", err)
	}
	return reminders, nil
}

// PrintReminders writes the Sent table, newest first, and the Planned table, soonest first, with
// every moment in the viewer's zone. A planned step whose due moment has passed goes out with the
// next daily run, so it reads "next run" rather than a moment in the past.
func PrintReminders(out io.Writer, rem client.TicketExpirationReminders) error {
	_, _ = fmt.Fprintln(out, "Sent")
	if len(rem.Sent) == 0 {
		_, _ = fmt.Fprintln(out, "No reminders sent yet.")
	} else {
		w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
		_, _ = fmt.Fprintln(w, "SENT AT\tSTEP\tRECIPIENT\tFOR EXPIRY")
		for _, s := range rem.Sent {
			recipient := guardrail.PersonName(optionalText(s.RecipientFirstName), optionalText(s.RecipientLastName),
				s.RecipientID)
			_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\n", dates.FormatInstant(s.SentAt), reminderStep(s.LeadDays),
				recipient, dates.FormatInstantWithOffset(s.ExpiresAt))
		}
		if err := w.Flush(); err != nil {
			return fmt.Errorf("failed to write the sent reminders: %w", err)
		}
	}
	_, _ = fmt.Fprintln(out, "\nPlanned")
	if len(rem.Planned) == 0 {
		_, _ = fmt.Fprintln(out, "Nothing planned.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "DUE\tSTEP\tRECIPIENTS")
	now := time.Now()
	for _, p := range rem.Planned {
		due := dates.FormatInstant(p.DueAt)
		if dates.InstantPassed(p.DueAt, now) {
			due = "next run"
		}
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\n", due, reminderStep(p.LeadDays), recipientNames(p.Recipients))
	}
	if err := w.Flush(); err != nil {
		return fmt.Errorf("failed to write the planned reminders: %w", err)
	}
	return nil
}

// reminderStep names a reminder step by its lead: "30 days before", "1 day before", or "expired"
// for the reminder sent once the expiry has passed.
func reminderStep(leadDays int) string {
	switch leadDays {
	case 0:
		return "expired"
	case 1:
		return "1 day before"
	default:
		return fmt.Sprintf("%d days before", leadDays)
	}
}

// recipientNames lists the people of a planned step by name, by user id when the profile has no
// printable name.
func recipientNames(recipients []client.TicketReminderRecipient) string {
	names := make([]string, len(recipients))
	for i, p := range recipients {
		names[i] = guardrail.PersonName(optionalText(p.FirstName), optionalText(p.LastName), p.UserID)
	}
	return strings.Join(names, ", ")
}

// optionalText reads a name the API leaves out (nil) as empty, so the person's id stands in.
func optionalText(value *string) string {
	if value == nil {
		return ""
	}
	return *value
}
