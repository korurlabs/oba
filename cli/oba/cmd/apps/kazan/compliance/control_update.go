package compliance

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const controlUpdateHelp = `Changes only the fields given in one JSON object on stdin; every other field keeps its value.
The command reads the control, lays the keys over its current values and sends every field back,
since the API replaces them all; the outcome is kept, and the status is kept unless given (or
derived anew when the outcome changes). null clears the description and the category; name,
expected and weight cannot be cleared. A key the API does not know is refused before anything is
sent, and when every key already has its value nothing is sent. 'control outcome' and 'control
status' change those alone.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance control update KCTL-07 <<'EOF'
  {"weight": 20, "description": null}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance control update KCTL-07 < patch.json

` + controlRefHelp

func newControlUpdateCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "update <control>",
		Short: "Change the given fields of a control from one JSON object on stdin",
		Long:  controlUpdateHelp,
		Args:  cobra.MinimumNArgs(1),
		RunE:  runControlUpdate,
	}
	cmd.SetHelpFunc(fieldHelp(controlUpdateHelp, compliance.ControlFields, false))
	return cmd
}

// runControlUpdate changes the given keys of one control. The key and name it prints come from the
// API, so they pass through guardrail.OneLine in Label.
func runControlUpdate(cmd *cobra.Command, args []string) error {
	given, err := readUpdateObject(cmd, false)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	result, sent, err := compliance.UpdateControl(c, controlArg(args), given)
	if err != nil {
		return err
	}
	return printUpdate(cmd, "control", compliance.Label(result), sent, result.Raw)
}
