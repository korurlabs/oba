package compliance

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const controlUpdateHelp = `Changes only the fields given in one JSON object on stdin; every other field keeps its value.

The keys are the API's field names. "version" is required: the control's version as
'control get --json' prints it. When someone changed the control since that read, nothing is
written and the command says so; run get again and redo the edit. The command reads the
control, lays the keys over its current values and sends every field back, since the API
replaces them all. The outcome is kept, and the status is kept unless given (or derived anew
when the outcome changes). null clears the description and the category; name, expected and
weight cannot be cleared. "requirementIds" is the control's full list of linked requirement ids
over every framework, and "assetIds" the full list of the assets it protects; without them the
current links are read and sent back unchanged, and [] unlinks all. A key the API does not know
is refused before anything is sent, and when every key already has its value nothing is sent.
'control outcome' and 'control status' change those alone.

--asset names an asset the control protects, by its key, and may be repeated: the keys are
resolved exactly and the control's assets become exactly those (with --asset alone, pass only
the version). An asset shows its controls in 'asset get'.

The control as 'control get --json' prints it can be edited and piped back: its id, key,
number and updatedAt are accepted, and the id and key must be those of the control named.

  oba kazan compliance control get KCTL-07 --json > control.json
  oba kazan compliance control update KCTL-07 < control.json

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance control update KCTL-07 <<'EOF'
  {"version": 3, "weight": 20, "description": null}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance control update KCTL-07 < patch.json
  echo '{"version": 3}' | oba kazan compliance control update KCTL-23 --asset KAST-01 --asset KAST-04

` + controlRefHelp

func newControlUpdateCmd() *cobra.Command {
	var assets []string
	cmd := &cobra.Command{
		Use:   "update <control> [--asset KAST-03]... < control.json",
		Short: "Change the given fields and the assets of a control from one JSON object on stdin, with its version",
		Long:  controlUpdateHelp,
		Args:  cobra.MinimumNArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runControlUpdate(cmd, args, assets)
		},
	}
	cmd.Flags().StringSliceVar(&assets, "asset", nil, "asset key, such as KAST-03; repeat or separate with commas; replaces the assets")
	cmd.SetHelpFunc(fieldHelp(controlUpdateHelp, compliance.ControlUpdateFields, false))
	return cmd
}

// runControlUpdate changes the given keys of one control and, when --asset names any, its assets,
// in one write. The key and name it prints come from the API, so they pass through
// guardrail.OneLine in Label.
func runControlUpdate(cmd *cobra.Command, args []string, assets []string) error {
	given, err := readUpdateObject(cmd, len(assets) > 0)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := compliance.LoadFields(c, compliance.ControlUpdateFields)
	if err != nil {
		return err
	}
	result, sent, err := compliance.UpdateControl(c, fields, controlArg(args), given, assets)
	if err != nil {
		return err
	}
	label := compliance.Label(result.Key, result.Name, result.ID)
	if !sent {
		return printUpdate(cmd, "control", label, false, result.Raw)
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Updated control %s (version %d)\n", label, result.Version)
	return nil
}
