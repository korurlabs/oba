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

` + controlsHelp + ` A playbook created without --control links no control.

Every value is checked before any call.

  oba kazan playbook create --title "Ransomware on a file server" \
    --description "Files are being encrypted and a ransom note appears. Contain first: isolate the hosts before restoring." \
    --runbook KRBK-04 --runbook KRBK-01 --control KCTL-07`

func newCreateCmd() *cobra.Command {
	var title, desc string
	var runbooks runbookFlags
	var controls controlFlags
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create a playbook from --title and its --runbook and --control values",
		Long:  createHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runCreate(cmd, title, desc, runbooks, controls)
		},
	}
	f := cmd.Flags()
	f.StringVar(&title, "title", "", "playbook title, the scenario it answers (required)")
	f.StringVar(&desc, "description", "", "the scenario in more detail and any guidance for the agent, such as \"contain first\"")
	runbooks.add(cmd)
	controls.add(cmd, false)
	return cmd
}

func runCreate(cmd *cobra.Command, title, desc string, runbooks runbookFlags, controls controlFlags) error {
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
	if err := controls.check(); err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	// The controls resolve first, so that a refused control stops the command before anything is written.
	controlIDs, err := controls.resolve(c)
	if err != nil {
		return err
	}
	runbookIDs, err := runbooks.resolve(c.Unrecorded())
	if err != nil {
		return err
	}
	created, err := c.CreatePlaybook(client.PlaybookWriteRequest{
		Title: strings.TrimSpace(title), Description: descValue, RunbookIDs: runbookIDs, ControlIDs: controlIDs,
	})
	if err != nil {
		return explainControlRefusal(err)
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created playbook %s\n", label(created.Key, created.Title))
	return nil
}
