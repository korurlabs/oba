package mailsender

import (
	"fmt"
	"io"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// List reads every mail sender of the organization in one call, ordered by mail address.
func List(c *client.Client) ([]client.MailSender, error) {
	return c.ListMailSenders()
}

// PrintList writes the mail senders as a table: mail address, type, id. Every cell is sanitized
// onto one line, since the addresses are typed by users.
func PrintList(out io.Writer, senders []client.MailSender) error {
	if len(senders) == 0 {
		_, _ = fmt.Fprintln(out, "No mail senders.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "MAIL ADDRESS\tTYPE\tID")
	for _, sender := range senders {
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\n", cell(sender.MailAddress), cell(sender.Type), cell(sender.ID))
	}
	return w.Flush()
}
