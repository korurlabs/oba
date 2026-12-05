// Package compliance builds the oba kazan compliance commands: read the compliance score of the
// organization and its trend, list, read, create, change and delete the controls behind it, and
// read the frameworks and the Statement of Applicability and import the control links to them, and
// manage the asset inventory, the risk register and the evidence behind the controls.
package compliance

import (
	"bufio"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

const controlRefHelp = "A control is named by its key (such as KCTL-07), its id or its name. A key is read through " +
	"the exact key filter of the control list, case ignored: KCTL-07 never finds KCTL-070, and KCTL-7 finds nothing, " +
	"since keys have at least two digits. An argument shaped like a key is always read as a key. A name matches " +
	"exactly, else with case ignored, never in part. A name of several words needs no quotes."

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

// NewCmd builds the oba kazan compliance command with its subcommands. The score belongs to the
// organization, so no subcommand reads --board.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "compliance",
		Short: "Read the compliance score of the organization and manage its controls and settings",
		Long: "Reads the compliance score of the current organization: the weighted result of its controls, " +
			"with a level, one percentage per category and a daily trend, and the organization's readiness " +
			"against frameworks such as ISO/IEC 27001 with its Statement of Applicability. It belongs to the " +
			"organization, not to a board, so --board does not apply; --org selects another organization.\n\n" +
			"Every member may read the score, the controls, the settings and the requirements; only an owner or " +
			"admin may change the controls, the settings, applicability and the links.\n\n" +
			"The asset inventory, the risk register and the evidence (asset, risk, evidence) need a server that " +
			"serves them; until then those commands say they are not available yet.",
	}
	cmd.AddCommand(newShowCmd(), newTrendCmd(), newControlCmd(), newSettingsCmd(),
		newFrameworkCmd(), newRequirementCmd(), newMappingCmd(), newAssetCmd(), newRiskCmd(), newEvidenceCmd())
	return cmd
}

// controlArg joins the arguments, so that a name of several words needs no quotes. An empty
// result is refused by the compliance package before any call.
func controlArg(args []string) string {
	return strings.TrimSpace(strings.Join(args, " "))
}

// interactive reports whether the command may ask a question: stdin is a terminal and the output
// is not --json.
func interactive() bool {
	return stdinIsTerminal() && !jsonout.Enabled()
}

// confirm asks question on the terminal and reports whether the answer was yes.
func confirm(cmd *cobra.Command, question string) (bool, error) {
	src := cmd.InOrStdin()
	return terminal.Confirm(bufio.NewReader(src), src, cmd.OutOrStdout(), question)
}

// changed returns the flag's value when the flag was given, else nil, so that an empty value
// given on purpose is still sent.
func changed(cmd *cobra.Command, name, value string) *string {
	if !cmd.Flags().Changed(name) {
		return nil
	}
	return &value
}

// changedInt returns the number flag's value when the flag was given, else nil.
func changedInt(cmd *cobra.Command, name string, value int) *int {
	if !cmd.Flags().Changed(name) {
		return nil
	}
	return &value
}
