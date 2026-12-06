package compliance

import (
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const controlUpdateHelp = `Changes only the fields given in one JSON object on stdin; every other field keeps its value.
The command reads the control, lays the keys over its current values and sends every field back,
since the API replaces them all; the outcome is kept, and the status is kept unless given (or
derived anew when the outcome changes). null clears the description and the category; name,
expected and weight cannot be cleared. A key the API does not know is refused before anything is
sent, and when every key already has its value nothing is sent. 'control outcome' and 'control
status' change those alone.

--asset names an asset the control protects, by its key, and may be repeated: the keys are
resolved exactly and the control's assets become exactly those (with --asset alone, pass {}). An
asset shows its controls in 'asset get'.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance control update KCTL-07 <<'EOF'
  {"weight": 20, "description": null}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance control update KCTL-07 < patch.json
  echo '{}' | oba kazan compliance control update KCTL-23 --asset KAST-01 --asset KAST-04

` + controlRefHelp

func newControlUpdateCmd() *cobra.Command {
	var assets []string
	cmd := &cobra.Command{
		Use:   "update <control> [--asset KAST-03]...",
		Short: "Change the given fields and the assets of a control from one JSON object on stdin",
		Long:  controlUpdateHelp,
		Args:  cobra.MinimumNArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runControlUpdate(cmd, args, assets)
		},
	}
	cmd.Flags().StringSliceVar(&assets, "asset", nil, "asset key, such as KAST-03; repeat or separate with commas; replaces the assets")
	cmd.SetHelpFunc(fieldHelp(controlUpdateHelp, compliance.ControlFields, false))
	return cmd
}

// runControlUpdate changes the given keys of one control, then its assets when --asset names
// any. The key and name it prints come from the API, so they pass through guardrail.OneLine in
// Label.
func runControlUpdate(cmd *cobra.Command, args []string, assets []string) error {
	given, err := readUpdateObject(cmd, len(assets) > 0)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	var control client.ComplianceControl
	sent := false
	if len(given) > 0 {
		control, sent, err = compliance.UpdateControl(c, controlArg(args), given)
		if err != nil {
			return err
		}
		if err := printUpdate(cmd, "control", compliance.Label(control), sent, control.Raw); err != nil {
			return err
		}
	} else if control, err = compliance.ResolveControl(c, controlArg(args)); err != nil {
		return err
	}
	if len(assets) == 0 {
		return nil
	}
	linked, changed, err := compliance.SetControlAssets(c, control, assets)
	if err != nil {
		if sent {
			return fmt.Errorf("%w (the fields of control %s were updated before the failure)", err, compliance.Label(control))
		}
		return err
	}
	// The asset write answers the assets alone; the control stays the result, as without --asset.
	if err := jsonresult.Set(control.Raw); err != nil {
		return err
	}
	keys := make([]string, len(linked))
	for i, k := range linked {
		keys[i] = guardrail.OneLine(k)
	}
	out := cmd.OutOrStdout()
	if !changed {
		_, _ = fmt.Fprintf(out, "Nothing to change: control %s already protects %s.\n", compliance.Label(control),
			strings.Join(keys, ", "))
		return nil
	}
	_, _ = fmt.Fprintf(out, "Set the assets of control %s: %s\n", compliance.Label(control), strings.Join(keys, ", "))
	return nil
}
