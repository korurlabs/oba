package mailsender

import (
	"bufio"
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/otak/mailsender"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const deleteHelp = `Deletes a mail sender, given by its id or its mail address (case ignored), after asking for
confirmation; without a terminal to ask on, pass --yes. The outreaches sent from it stay sent. Only
an admin or owner of the organization may delete one.

  oba otak mail-sender delete sales@example.com
  oba otak mail-sender delete <mailSenderId> --yes`

func newDeleteCmd() *cobra.Command {
	var yes bool
	cmd := &cobra.Command{
		Use:   "delete <mailSenderId|mailAddress>",
		Short: "Delete a mail sender; needs the ADMIN role",
		Long:  deleteHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runDelete(cmd, args[0], yes)
		},
	}
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "delete without asking for confirmation")
	return cmd
}

func runDelete(cmd *cobra.Command, ref string, yes bool) error {
	if !yes && !stdinIsTerminal() {
		return terminal.ErrDeleteNeedsYes
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	sender, err := mailsender.Find(c, ref)
	if err != nil {
		return err
	}
	address := guardrail.OneLine(sender.MailAddress)
	out := cmd.OutOrStdout()
	if !yes {
		src := cmd.InOrStdin()
		confirmed, err := terminal.Confirm(bufio.NewReader(src), src, out, fmt.Sprintf("Delete mail sender %s?", address))
		if err != nil {
			return err
		}
		if !confirmed {
			// The list read to find the sender is not the result of a cancelled run.
			jsonresult.Nothing()
			_, _ = fmt.Fprintln(out, "Cancelled.")
			return nil
		}
	}
	if err := mailsender.Delete(c, sender); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(out, "Deleted mail sender %s (%s)\n", guardrail.OneLine(sender.ID), address)
	return nil
}
