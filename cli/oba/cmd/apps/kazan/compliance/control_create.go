package compliance

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const controlCreateHelp = `Creates one control from one JSON object on stdin and prints its new key. The keys are the
API's field names and the values go to the API unchanged; a key the API does not know is refused
before anything is sent. A name is unique in the organization. Without outcome the control starts
as TODO; without status the API derives it from the outcome. Only an owner or admin may create
one.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance control create <<'EOF'
  {"name": "MFA enforced", "expected": "Every account signs in with MFA",
   "weight": 10, "category": "IDENTITY"}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance control create < control.json`

func newControlCreateCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create a control from one JSON object on stdin",
		Long:  controlCreateHelp,
		Args:  cobra.NoArgs,
		RunE:  runControlCreate,
	}
	cmd.SetHelpFunc(fieldHelp(controlCreateHelp, compliance.ControlCreateFields, true))
	return cmd
}

func runControlCreate(cmd *cobra.Command, _ []string) error {
	data, obj, err := readCreateObject(cmd)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := compliance.LoadFields(c, compliance.ControlCreateFields)
	if err != nil {
		return err
	}
	created, err := compliance.CreateControl(c, fields, data, obj)
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created control %s\n", compliance.Label(created.Key, created.Name, created.ID))
	return nil
}
