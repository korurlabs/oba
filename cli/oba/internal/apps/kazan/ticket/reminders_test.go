package ticket

import (
	"bytes"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestRecipientNamesFallsBackToTheIdWhenNoNameIsPrintable(t *testing.T) {
	ada, lovelace := "Ada", " Lovelace "
	controlOnly := "\x1b\x07"
	recipients := []client.TicketReminderRecipient{
		{UserID: "u-ada", FirstName: &ada, LastName: &lovelace},
		{UserID: "u-control", FirstName: &controlOnly, LastName: nil},
		{UserID: "u-none"},
	}

	got := recipientNames(recipients)

	if want := "Ada Lovelace, u-control, u-none"; got != want {
		t.Errorf("recipientNames = %q, want %q", got, want)
	}
}

func TestPrintRemindersShowsTheRecipientIdWhenTheSentNameIsOnlyControlCharacters(t *testing.T) {
	controlOnly, alsoControl := "\x1b\x07\t", "\x07"
	ada, lovelace := "Ada", "Lovelace"
	rem := client.TicketExpirationReminders{Sent: []client.TicketSentReminder{
		{RecipientID: "u-control", RecipientFirstName: &controlOnly, RecipientLastName: &alsoControl,
			LeadDays: 30, ExpiresAt: "2027-01-31T00:00:00Z", SentAt: "2027-01-01T08:00:00Z"},
		{RecipientID: "u-ada", RecipientFirstName: &ada, RecipientLastName: &lovelace, LeadDays: 7,
			ExpiresAt: "2027-01-31T00:00:00Z", SentAt: "2027-01-24T08:00:00Z"},
		{RecipientID: "u-nil", LeadDays: 1, ExpiresAt: "2027-01-31T00:00:00Z", SentAt: "2027-01-30T08:00:00Z"},
	}}
	var out bytes.Buffer

	if err := PrintReminders(&out, rem); err != nil {
		t.Fatalf("PrintReminders: %v", err)
	}

	if strings.Contains(out.String(), "u-ada") || !strings.Contains(out.String(), "Ada Lovelace") {
		t.Errorf("output does not name the recipient by first and last name:\n%s", out.String())
	}
	for _, id := range []string{"u-control", "u-nil"} {
		if !strings.Contains(out.String(), id) {
			t.Errorf("output lacks recipient %q:\n%s", id, out.String())
		}
	}
	if strings.ContainsAny(out.String(), "\x1b\x07") {
		t.Errorf("output carries control characters: %q", out.String())
	}
}
