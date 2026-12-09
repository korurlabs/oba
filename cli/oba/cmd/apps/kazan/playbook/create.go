package playbook

import (
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const createHelp = `Creates one playbook and prints its new key; it needs the owner or admin role. --title is
required, --description optional: it describes the scenario and carries any guidance for the
agent, such as which runbook comes first.

` + runbooksHelp + `

Every value is checked before any call.

  oba kazan playbook create --title "Ransomware on a file server" \
    --description "Files are being encrypted and a ransom note appears. Contain first: isolate the hosts before restoring." \
    --runbook KRBK-04 --runbook KRBK-01`

func newCreateCmd() *cobra.Command {
	var title, desc string
	var runbooks runbookFlags
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create a playbook from --title and its --runbook values",
		Long:  createHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runCreate(cmd, title, desc, runbooks)
		},
	}
	f := cmd.Flags()
	f.StringVar(&title, "title", "", "playbook title, the scenario it answers (required)")
	f.StringVar(&desc, "description", "", "the scenario in more detail and any guidance for the agent, such as \"contain first\"")
	runbooks.add(cmd)
	return cmd
}

func runCreate(cmd *cobra.Command, title, desc string, runbooks runbookFlags) error {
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
	if err := runbooks.check(); err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	runbookIDs, err := runbooks.resolve(c.Unrecorded())
	if err != nil {
		return err
	}
	created, err := c.CreatePlaybook(client.PlaybookWriteRequest{
		Title: strings.TrimSpace(title), Description: descValue, RunbookIDs: runbookIDs,
	})
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created playbook %s\n", label(created.Key, created.Title))
	return nil
}
