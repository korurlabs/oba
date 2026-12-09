package playbook

import (
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const createHelp = `Creates one playbook and prints its new key; it needs the owner or admin role. --title is
required, --description optional.

` + entriesHelp + `

Every value is checked before any call.

  oba kazan playbook create --title "Ransomware on a file server" \
    --description "Files are being encrypted and a ransom note appears." \
    --runbook KRBK-04 --when "Always first: isolate the infected hosts from the network." \
    --runbook KRBK-01 --when "When backups are intact: restore the encrypted shares from the last clean backup."`

func newCreateCmd() *cobra.Command {
	var title, desc string
	var entries entryFlags
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create a playbook from --title and --runbook/--when pairs",
		Long:  createHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runCreate(cmd, title, desc, entries)
		},
	}
	f := cmd.Flags()
	f.StringVar(&title, "title", "", "playbook title, the scenario it answers (required)")
	f.StringVar(&desc, "description", "", "the scenario in more detail: what is seen when it happens")
	entries.add(cmd)
	return cmd
}

func runCreate(cmd *cobra.Command, title, desc string, entries entryFlags) error {
	if !cmd.Flags().Changed("title") {
		return fmt.Errorf("--title is required")
	}
	if err := checkTitle(title); err != nil {
		return err
	}
	descValue, err := description(desc)
	if err != nil {
		return err
	}
	if err := entries.check(); err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	runbooks, err := entries.resolve(c.Unrecorded())
	if err != nil {
		return err
	}
	created, err := c.CreatePlaybook(client.PlaybookWriteRequest{
		Title: strings.TrimSpace(title), Description: descValue, Runbooks: runbooks,
	})
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created playbook %s\n", label(created.Key, created.Title))
	return nil
}
