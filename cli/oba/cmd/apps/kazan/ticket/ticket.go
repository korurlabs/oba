// Package ticket builds the oba kazan ticket commands: list the tickets of a board, of every
// board or of the signed-in user, and read, create, change, delete, restore, move and order
// tickets.
package ticket

import (
	"bufio"
	"encoding/json"
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/apps/kazan/boardflag"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/ticket"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const ticketRefHelp = "A ticket is named by its key, such as OPS-42, whose prefix names its board, or by its id, " +
	"whose board is --board or the default board."

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

// NewCmd builds the oba kazan ticket command with its subcommands. It reads --board from the
// oba kazan group it is added to.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "ticket",
		Short: "List, read, create, change, delete, restore, move and order tickets",
		Long:  "Create, list, update, delete, move, and restore tickets on a Kazan board.\n\n" + ticketRefHelp,
	}
	cmd.AddCommand(
		newListCmd(), newAllCmd(), newMineCmd(), newGetCmd(), newRemindersCmd(), newCreateCmd(), newUpdateCmd(),
		newDeleteCmd(), newRestoreCmd(), newMoveCmd(), newBulkMoveCmd(), newBulkDeleteCmd(), newOrderCmd(),
	)
	return cmd
}

// start returns a client in the current organization, which records the command's result for
// --json, and a resolver for the lookups of the run.
func start(cmd *cobra.Command) (*client.Client, *ticket.Resolver, error) {
	c, err := session.OrganizationClient()
	if err != nil {
		return nil, nil, err
	}
	return c, ticket.NewResolver(c, boardflag.Value(cmd), cmd.ErrOrStderr()), nil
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

// ticketArg returns the ticket the arguments name. The ticket is required: the picker of an
// interactive terminal is not offered.
func ticketArg(args []string) (string, error) {
	if len(args) == 0 || strings.TrimSpace(args[0]) == "" {
		return "", fmt.Errorf("name the ticket by its key, such as OPS-42, or its id")
	}
	return strings.TrimSpace(args[0]), nil
}

// changed returns the flag's value when the flag was given, else nil, so that an empty value
// given on purpose is still sent.
func changed(cmd *cobra.Command, name, value string) *string {
	if !cmd.Flags().Changed(name) {
		return nil
	}
	return &value
}

// ticketObject reads the one JSON object of a ticket create or update from stdin.
func ticketObject(cmd *cobra.Command) (map[string]json.RawMessage, error) {
	return ticket.ReadObject(cmd.InOrStdin(), stdinIsTerminal(), cmd.CommandPath())
}

// fieldHelp returns a help function that appends the live fields of schema, and of a drill, to
// the command's help, the required ones marked when markRequired is set. Without the API it
// prints the usage and the reason, and still succeeds.
func fieldHelp(intro, schema string, markRequired bool) func(*cobra.Command, []string) {
	return func(cmd *cobra.Command, args []string) {
		section := "Fields unavailable: "
		if c, err := session.UserClient(); err != nil {
			section += err.Error() + "."
		} else {
			section = ticket.FieldSection(c, schema, markRequired)
		}
		cmd.Long = intro + "\n\n" + section
		cmd.Root().HelpFunc()(cmd, args)
	}
}

// linkFlags holds the flags of create and update that name another record by key, name or
// e-mail. Each fills one id of the JSON object and is resolved before the call.
type linkFlags struct {
	assignee, reviewer, milestone, control, vulnerability, playbook, runbook, parent, sprint, asset string
}

// add adds the link flags to cmd, and --sprint when create is set: an update changes the sprint
// with 'oba kazan ticket move'.
func (l *linkFlags) add(cmd *cobra.Command, create bool) {
	f := cmd.Flags()
	f.StringVar(&l.assignee, "assignee", "", "assignee emails, user ids or agent names (comma separated); fills assigneeIds")
	f.StringVar(&l.reviewer, "reviewer", "", "reviewer emails or user ids (comma separated); fills reviewerIds")
	f.StringVar(&l.milestone, "milestone", "", "milestone id or name, on this board or a related board; fills milestoneId")
	f.StringVar(&l.control, "control", "", "compliance control the ticket implements: its key (such as KCTL-01), name or id; fills controlId")
	f.StringVar(&l.vulnerability, "vulnerability", "", "vulnerability the ticket fixes: its key (such as KVE-07) or id; fills vulnerabilityId")
	f.StringVar(&l.playbook, "playbook", "", "playbook key, such as KPBK-01, or id; fills playbookId of an INCIDENT or drill.playbookId of a DRILL")
	f.StringVar(&l.runbook, "runbook", "", "runbook key, such as KRBK-01, or id, that a PROCEDURE_TEST drill follows; fills drill.runbookId")
	f.StringVar(&l.parent, "parent", "", "parent ticket key or id; a sub-ticket lives on its parent's board; fills parentTicketId")
	f.StringVar(&l.asset, "asset", "", "inventory asset that expires: its key, such as KAST-03, or id; fills expiration.assetId of an EXPIRATION")
	if create {
		f.StringVar(&l.sprint, "sprint", "", "sprint name ('sprint' for the running one, else the newest); fills sprintId")
	}
}

// links is the link flags as given; a flag that was not given stays nil.
func (l linkFlags) links(cmd *cobra.Command) ticket.Links {
	return ticket.Links{
		Assignee:      changed(cmd, "assignee", l.assignee),
		Reviewer:      changed(cmd, "reviewer", l.reviewer),
		Milestone:     changed(cmd, "milestone", l.milestone),
		Control:       changed(cmd, "control", l.control),
		Vulnerability: changed(cmd, "vulnerability", l.vulnerability),
		Playbook:      changed(cmd, "playbook", l.playbook),
		Runbook:       changed(cmd, "runbook", l.runbook),
		Parent:        changed(cmd, "parent", l.parent),
		Sprint:        changed(cmd, "sprint", l.sprint),
		Asset:         changed(cmd, "asset", l.asset),
	}
}
