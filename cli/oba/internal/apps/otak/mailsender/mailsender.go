// Package mailsender lists, adds and deletes the mail senders of Otak: the mailboxes of the
// organization that outreach mail is sent from. Every member may list them; only admins and
// owners may add or delete one, which the API enforces.
package mailsender

import (
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

const emptyCell = "-"

// cell is value on one line with every terminal control removed, or "-" when nothing is left.
func cell(value string) string {
	clean := guardrail.OneLine(value)
	if clean == "" {
		return emptyCell
	}
	return clean
}
