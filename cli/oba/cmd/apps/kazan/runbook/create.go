package runbook

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const createHelp = `Creates one runbook from one JSON object on stdin and prints its new key; it needs the owner or
admin role. The keys are the API's field names and the values go to the API unchanged; a key the
API does not know, in the runbook or in a step, is refused before anything is sent. A runbook
has 1 to 50 steps, in the order the agent works them; command is optional.

` + linksHelp + ` A runbook created without them links no control and no asset.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan runbook create --control KCTL-07 --asset KAST-03 <<'EOF'
  {"title": "Restore production database to scratch",
   "description": "Proves that the production database can be restored within the RTO.",
   "steps": [{"title": "Find the latest restore point",
              "instructions": "Read the earliest and latest restore time of the server.",
              "command": "az postgres flexible-server show --name production-db --resource-group production",
              "expectedOutcome": "The earliest and latest restore time are printed."}]}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan runbook create < runbook.json`

func newCreateCmd() *cobra.Command {
	var links linkFlags
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create a runbook from one JSON object on stdin and its --control and --asset values",
		Long:  createHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runCreate(cmd, links)
		},
	}
	links.add(cmd, false)
	cmd.SetHelpFunc(fieldHelp(createHelp, createSchema, true))
	return cmd
}

// runCreate checks the keys, adds the controls and assets of the flags, or empty sets, and sends
// every other value as it was read: encoding/json only compacts a RawMessage, so the API alone
// judges them.
func runCreate(cmd *cobra.Command, links linkFlags) error {
	in, err := jsonStdin(cmd)
	if err != nil {
		return err
	}
	data, err := terminal.ReadStdin(in)
	if err != nil {
		return err
	}
	obj, err := terminal.ParseObject(data)
	if err != nil {
		return err
	}
	if err := links.check(obj); err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := loadFields(c, createSchema)
	if err != nil {
		return err
	}
	if err := fields.checkKeys(obj); err != nil {
		return err
	}
	if err := links.resolve(c, obj); err != nil {
		return err
	}
	withEmptyLinks(obj)
	created, err := c.CreateRunbook(obj)
	if err != nil {
		return explainLinkRefusal(err)
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created runbook %s\n", label(created.Key, created.Title))
	return nil
}
