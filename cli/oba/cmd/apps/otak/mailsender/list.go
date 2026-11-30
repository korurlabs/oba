package mailsender

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/otak/mailsender"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const listHelp = `Lists every mail sender of the current organization in one table, by mail address: MAIL ADDRESS,
TYPE (PERSONAL or SHARED), ID. Every member may list them.

  oba otak mail-sender list
  oba otak mail-sender list --json`

func newListCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "list",
		Short: "List the mail senders of the organization",
		Long:  listHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runList(cmd)
		},
	}
}

func runList(cmd *cobra.Command) error {
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	senders, err := mailsender.List(c)
	if err != nil {
		return err
	}
	return mailsender.PrintList(cmd.OutOrStdout(), senders)
}
