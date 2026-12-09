// Package runbook builds the oba kazan runbook commands: list, read, create, change and delete
// the runbooks of the organization. The agent of a procedure test reads the steps of its runbook
// with 'oba kazan runbook get'.
package runbook

import (
	"bufio"
	"fmt"
	"io"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const keyHelp = "A runbook is named by its whole key, such as KRBK-01, with case ignored; a bare number is not accepted."

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

// NewCmd builds the oba kazan runbook command with its subcommands. A runbook belongs to the
// organization, so no subcommand reads --board.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "runbook",
		Short: "List, read, create, change and delete the runbooks of the organization",
		Long: "A runbook is a reusable procedure: a title, a description and 1 to 50 ordered steps, each with a " +
			"title, instructions, an optional shell command and the outcome that passes it. A PROCEDURE_TEST drill " +
			"ticket names the runbook it follows, and the agent that works the ticket reads the steps with " +
			"'oba kazan runbook get <key>'. Each runbook gets a key, such as KRBK-01. Runbooks belong to the " +
			"organization, not to a board, so --board does not apply; --org selects another organization.\n\n" +
			"Every member may read runbooks; only an owner or admin may create, change or delete one.\n\n" +
			keyHelp,
	}
	cmd.AddCommand(newListCmd(), newGetCmd(), newCreateCmd(), newUpdateCmd(), newDeleteCmd())
	return cmd
}

// label names a runbook in command output by its key and title.
func label(key, title string) string {
	return fmt.Sprintf("%s %q", guardrail.OneLine(key), guardrail.OneLine(title))
}

// resolve finds the runbook arg names through the exact key filter. The read is a lookup and
// stays out of --json, so that the command's own call is its result.
func resolve(c *client.Client, arg string) (client.RunbookListItem, error) {
	return c.Unrecorded().FindRunbookByKey(arg)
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

// jsonStdin returns the input of create and update. A terminal on stdin means nothing was piped
// in, so the command fails at once instead of waiting for typed input.
func jsonStdin(cmd *cobra.Command) (io.Reader, error) {
	if stdinIsTerminal() {
		return nil, fmt.Errorf("no JSON on stdin; pass one JSON object, as 'oba kazan runbook %s --help' shows", cmd.Name())
	}
	return cmd.InOrStdin(), nil
}

// fieldHelp returns a help function that appends the live fields of schema and of a step to the
// command's help, the required ones marked when markRequired is set. Without the API it prints
// the usage and the reason, and still succeeds.
func fieldHelp(intro, schema string, markRequired bool) func(*cobra.Command, []string) {
	return func(cmd *cobra.Command, args []string) {
		section := "Fields unavailable: "
		if c, err := session.UserClient(); err != nil {
			section += err.Error() + "."
		} else {
			section = fieldSection(c, schema, markRequired)
		}
		cmd.Long = intro + "\n\n" + section
		cmd.Root().HelpFunc()(cmd, args)
	}
}
