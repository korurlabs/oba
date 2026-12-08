package playbook

import (
	"encoding/json"
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const createHelp = `Creates one playbook from one JSON object on stdin and prints its new key; it needs the owner or
admin role. The keys are the API's field names and the values go to the API unchanged; a key the
API does not know, in the playbook or in a step, is refused before anything is sent. A playbook
has 1 to 50 steps, in the order the agent works them; command is optional.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan playbook create <<'EOF'
  {"title": "Restore production database to scratch",
   "description": "Proves that the production database can be restored within the RTO.",
   "steps": [{"title": "Find the latest restore point",
              "instructions": "Read the earliest and latest restore time of the server.",
              "command": "az postgres flexible-server show --name production-db --resource-group production",
              "expectedOutcome": "The earliest and latest restore time are printed."}]}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan playbook create < playbook.json`

func newCreateCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create a playbook from one JSON object on stdin",
		Long:  createHelp,
		Args:  cobra.NoArgs,
		RunE:  runCreate,
	}
	cmd.SetHelpFunc(fieldHelp(createHelp, createSchema, true))
	return cmd
}

// runCreate checks the keys and sends the text that was read as it is: encoding/json only
// compacts a RawMessage, so every value reaches the API as it was given, and the API alone
// judges them.
func runCreate(cmd *cobra.Command, _ []string) error {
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
	created, err := c.CreatePlaybook(json.RawMessage(data))
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created playbook %s\n", label(created.Key, created.Title))
	return nil
}
