package compliance

import (
	"fmt"
	"io"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const controlUpdateHelp = `Changes only the fields given in one JSON object on stdin; every other field keeps its value.
The keys are the API's field names. "version" is required: the control's version as
'control get --json' prints it. When someone changed the control since that read, nothing is
written and the command says so; run get again and redo the edit. The command reads the
control, lays the keys over its current values and sends every field back, since the API
replaces them all. null clears the description and the category. "requirementIds" is the
control's full list of linked requirement ids over every framework; without it the current links
are read and sent back unchanged, and [] unlinks all. A key the API does not know is refused
before anything is sent, and when every key already has its value nothing is sent.
'control outcome' and 'control status' change those alone.

The control as 'control get --json' prints it can be edited and piped back: its id, key,
number and updatedAt are accepted, and the id and key must be those of the control named.

  oba kazan compliance control get KCTL-07 --json > control.json
  oba kazan compliance control update KCTL-07 < control.json

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance control update KCTL-07 <<'EOF'
  {"version": 3, "weight": 20, "description": null}
  EOF

` + controlRefHelp

func newControlUpdateCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "update <control> < control.json",
		Short: "Change the given fields of a control from one JSON object on stdin, with its version",
		Long:  controlUpdateHelp,
		RunE:  runControlUpdate,
	}
	cmd.SetHelpFunc(controlUpdateFieldHelp)
	return cmd
}

// runControlUpdate changes the given keys of one control. The key and name it prints come from the
// API, so they pass through guardrail.OneLine in Label.
func runControlUpdate(cmd *cobra.Command, args []string) error {
	in, err := controlStdin(cmd)
	if err != nil {
		return err
	}
	given, err := terminal.ReadStdinObject(in)
	if err != nil {
		return err
	}
	if len(given) == 0 {
		return terminal.ErrNothingToUpdate
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := compliance.LoadControlUpdateFields(c)
	if err != nil {
		return err
	}
	result, sent, err := compliance.UpdateControl(c, fields, controlArg(args), given)
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	if !sent {
		_, _ = fmt.Fprintf(out, "Nothing to update: control %s already has these values.\n", compliance.Label(result.Key, result.Name, result.ID))
		return nil
	}
	_, _ = fmt.Fprintf(out, "Updated control %s (version %d)\n", compliance.Label(result.Key, result.Name, result.ID), result.Version)
	return nil
}

// controlStdin returns the input of control update. A terminal on stdin means nothing was piped
// in, so the command fails at once instead of waiting for typed input.
func controlStdin(cmd *cobra.Command) (io.Reader, error) {
	if stdinIsTerminal() {
		return nil, fmt.Errorf("no JSON on stdin; pass one JSON object, as 'oba kazan compliance control %s --help' shows", cmd.Name())
	}
	return cmd.InOrStdin(), nil
}

// controlUpdateFieldHelp appends the live fields of the control update request to the help of
// control update. Without the API it prints the usage and the reason, and still succeeds.
func controlUpdateFieldHelp(cmd *cobra.Command, args []string) {
	section := "Fields unavailable: "
	if c, err := session.UserClient(); err != nil {
		section += err.Error() + "."
	} else {
		section = compliance.ControlUpdateFieldSection(c)
	}
	cmd.Long = controlUpdateHelp + "\n\n" + section
	cmd.Root().HelpFunc()(cmd, args)
}
