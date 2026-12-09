// Package playbook builds the oba kazan playbook commands: list, read, create, change and delete
// the playbooks of the organization. The agent of an INCIDENT ticket, or of a RESPONSE_EXERCISE or
// CHAOS_EXPERIMENT drill, reads its playbook with 'oba kazan playbook get' and decides which of its
// runbooks to run and in what order.
package playbook

import (
	"bufio"
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

const keyHelp = "A playbook is named by its whole key, such as KPBK-01, with case ignored; a bare number is not accepted."

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

// NewCmd builds the oba kazan playbook command with its subcommands. A playbook belongs to the
// organization, so no subcommand reads --board.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "playbook",
		Short: "List, read, create, change and delete the playbooks of the organization",
		Long: "A playbook is the response to one scenario, such as ransomware or a lost database: a title, a " +
			"description and a set of 1 to 20 runbooks. The description carries the scenario and any guidance for " +
			"the agent, such as \"contain first\"; the runbooks have no order and no condition. " +
			"An alert route or a person gives an INCIDENT ticket its playbook, a RESPONSE_EXERCISE drill rehearses " +
			"one and a CHAOS_EXPERIMENT drill may put one under test. The agent working the ticket reads it with " +
			"'oba kazan playbook get <key>', decides which of its runbooks apply and in what order, and the person " +
			"who approves its plan sees that choice. Each playbook gets a key, such as KPBK-01. Playbooks belong to the " +
			"organization, not to a board, so --board does not apply; --org selects another organization.\n\n" +
			"Every member may read playbooks; only an owner or admin may create, change or delete one.\n\n" +
			keyHelp,
	}
	cmd.AddCommand(newListCmd(), newGetCmd(), newCreateCmd(), newUpdateCmd(), newDeleteCmd())
	return cmd
}

// label names a playbook in command output by its key and title.
func label(key, title string) string {
	return fmt.Sprintf("%s %q", guardrail.OneLine(key), guardrail.OneLine(title))
}

// resolve finds the playbook arg names through the exact key filter. The read is a lookup and
// stays out of --json, so that the command's own call is its result.
func resolve(c *client.Client, arg string) (client.PlaybookListItem, error) {
	return c.Unrecorded().FindPlaybookByKey(arg)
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

// indent makes value terminal-safe and puts prefix before each of its lines.
func indent(value, prefix string) string {
	lines := strings.Split(guardrail.Sanitize(value), "\n")
	for i, l := range lines {
		lines[i] = prefix + l
	}
	return strings.Join(lines, "\n")
}
