package mailsender

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/otak/mailsender"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const addHelp = `Adds a mailbox of the organization's Microsoft 365 tenant as a mail sender. --type personal (the
default) looks the mailbox up by the user principal name; --type shared looks a shared mailbox up by
its mail address. The API checks that the mailbox exists and refuses an address the organization
already has. Only an admin or owner of the organization may add one.

  oba otak mail-sender add jane@example.com
  oba otak mail-sender add sales@example.com --type shared`

func newAddCmd() *cobra.Command {
	var senderType string
	cmd := &cobra.Command{
		Use:   "add <mailAddress>",
		Short: "Add a mail sender; needs the ADMIN role",
		Long:  addHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runAdd(cmd, args[0], senderType)
		},
	}
	cmd.Flags().StringVar(&senderType, "type", "personal", "the kind of mailbox: personal or shared, case ignored")
	return cmd
}

func runAdd(cmd *cobra.Command, mailAddress, senderType string) error {
	apiType, err := mailsender.Type(senderType)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	sender, err := mailsender.Add(c, mailsender.AddInput{MailAddress: mailAddress, Type: apiType})
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Added mail sender %s (%s, %s)\n", guardrail.OneLine(sender.ID),
		guardrail.OneLine(sender.MailAddress), guardrail.OneLine(sender.Type))
	return nil
}
