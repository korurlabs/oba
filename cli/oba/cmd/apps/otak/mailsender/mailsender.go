// Package mailsender builds oba otak mail-sender: list, add and delete the mailboxes of the
// organization that outreach mail is sent from.
package mailsender

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

// NewCmd builds oba otak mail-sender with its subcommands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "mail-sender",
		Short: "List, add and delete the mailboxes outreach mail is sent from",
		Long: "A mail sender is a mailbox of the organization that a MAIL outreach is sent from. A PERSONAL " +
			"sender is a user's own mailbox, found by the user principal name; a SHARED sender is a shared " +
			"mailbox, found by its mail address. A sender cannot be changed: delete a wrong address and add it again.",
	}
	cmd.AddCommand(newListCmd(), newAddCmd(), newDeleteCmd())
	return cmd
}
