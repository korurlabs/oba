package compliance

import (
	"encoding/json"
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
The keys are the API's field names. "version" is required: the control's version as
'control get --json' prints it. When someone changed the control since that read, nothing is
written and the command says so; run get again and redo the edit. The command reads the
control, lays the keys over its current values and sends every field back, since the API
replaces them all. null clears the description and the category. "requirementIds" is the
control's full list of linked requirement ids over every framework; without it the current links
are read and sent back unchanged, and [] unlinks all. A key the API does not know is refused
before anything is sent, and when every key already has its value nothing is sent.
'control outcome' and 'control status' change those alone.

--asset names an asset the control protects, by its key, and may be repeated: the keys are
resolved exactly and the control's assets become exactly those (with --asset alone, pass {}). An
asset shows its controls in 'asset get'.

The control as 'control get --json' prints it can be edited and piped back: its id, key,
number and updatedAt are accepted, and the id and key must be those of the control named.

  oba kazan compliance control get KCTL-07 --json > control.json
  oba kazan compliance control update KCTL-07 < control.json

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance control update KCTL-07 <<'EOF'
  {"version": 3, "weight": 20, "description": null}
  EOF

  echo '{}' | oba kazan compliance control update KCTL-23 --asset KAST-01 --asset KAST-04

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
	cmd.SetHelpFunc(controlUpdateFieldHelp)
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
	var control client.ComplianceControlDetail
	sent := false
	if len(given) > 0 {
		control, sent, err = updateControlFields(cmd, c, controlArg(args), given)
		if err != nil {
			return err
		}
	} else if control, err = compliance.ResolveControlDetail(c, controlArg(args)); err != nil {
		return err
	}
	if len(assets) == 0 {
		return nil
	}
	label := compliance.Label(control.Key, control.Name, control.ID)
	linked, changed, err := compliance.SetControlAssets(c, control, assets)
	if err != nil {
		if sent {
			return fmt.Errorf("%w (the fields of control %s were updated before the failure)", err, label)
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
		_, _ = fmt.Fprintf(out, "Nothing to change: control %s already protects %s.\n", label, strings.Join(keys, ", "))
		return nil
	}
	_, _ = fmt.Fprintf(out, "Set the assets of control %s: %s\n", label, strings.Join(keys, ", "))
	return nil
}

// updateControlFields sends the given keys of the control arg names against the version they
// carry, and reports the result. The bool reports whether a call was sent.
func updateControlFields(cmd *cobra.Command, c *client.Client, arg string, given map[string]json.RawMessage) (client.ComplianceControlDetail, bool, error) {
	fields, err := compliance.LoadControlUpdateFields(c)
	if err != nil {
		return client.ComplianceControlDetail{}, false, err
	}
	result, sent, err := compliance.UpdateControl(c, fields, arg, given)
	if err != nil {
		return client.ComplianceControlDetail{}, false, err
	}
	out := cmd.OutOrStdout()
	label := compliance.Label(result.Key, result.Name, result.ID)
	if !sent {
		_, _ = fmt.Fprintf(out, "Nothing to update: control %s already has these values.\n", label)
		return result, false, nil
	}
	_, _ = fmt.Fprintf(out, "Updated control %s (version %d)\n", label, result.Version)
	return result, true, nil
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
