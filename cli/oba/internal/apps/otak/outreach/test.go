package outreach

import (
	"fmt"
	"io"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
)

// SendTest sends the mail of a MAIL outreach from the mailbox of mailSenderID to recipient, an
// address of a member or a mail sender of the organization, and returns the record of the test.
// The outreach stays as it was.
func SendTest(c *client.Client, outreachID, mailSenderID, recipient string) (client.OutreachTestSend, error) {
	return c.SendOutreachTest(outreachID, mailSenderID, recipient)
}

// ListTestSends reads the test sends of an outreach, newest first.
func ListTestSends(c *client.Client, outreachID string) ([]client.OutreachTestSend, error) {
	return c.ListOutreachTestSends(outreachID)
}

// TestSentLine is the line printed after a test send: where the test went and from which mailbox.
func TestSentLine(o client.Outreach, sent client.OutreachTestSend) string {
	return fmt.Sprintf("Sent a test of outreach %s (%s) to %s from %s",
		o.ID, orDash(o.Title), orDash(sent.SentTo), optional(sent.MailSenderAddress))
}

// PrintTestSends writes the test sends as one table: when (in the viewer's zone), to which address, from which mailbox,
// the subject, how many attachments went with it, and id. The body is left to --json.
func PrintTestSends(out io.Writer, sends []client.OutreachTestSend) error {
	if len(sends) == 0 {
		_, _ = fmt.Fprintln(out, "No test sends.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "SENT AT\tSENT TO\tSENDER\tSUBJECT\tATTACHMENTS\tID")
	for _, s := range sends {
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\t%d\t%s\n", orDash(dates.FormatInstant(s.SentAt)), orDash(s.SentTo), optional(s.MailSenderAddress),
			orDash(s.Subject), len(s.AttachmentNames), orDash(s.ID))
	}
	return w.Flush()
}
