package ticket

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/ticket"
)

const updateHelp = `Changes only the fields given in one JSON object on stdin; every other field keeps its value.

The keys are the API's field names and the values go to the API unchanged; a key the API does not
know, in the ticket or in its drill, is refused before anything is sent. The command reads the
ticket, lays the keys over its current values and sends every field back with the version it read,
since the API replaces them all. null clears an optional field, such as "controlId": null or
"parentTicketId": null, and [] empties assigneeIds, reviewerIds or labelIds; title, type, priority,
status and missionRank cannot be cleared. When every key already has its value nothing is sent.
When someone changed the ticket since the read, nothing is written and the command says so; run
it again. A status given alone is changed without the version, so it never fails on another edit.
The sprint or backlog is changed with 'oba kazan ticket move'.

The keys of "drill" are laid over the stored drill the same way. The drill type decides what is
kept: a PROCEDURE_TEST keeps its runbook and drops the playbook and the five experiment fields, a
RESPONSE_EXERCISE keeps its playbook and drops the runbook and the five, a CHAOS_EXPERIMENT keeps
the five and its playbook, if any, and drops the runbook. A drill that lacks what its type needs
is refused before the write.

The keys of "expiration" are laid over the stored expiration too: "renewalMonths": null makes it
one-off and "assetId": null unlinks the asset. A ticket keeps its type into and out of
EXPIRATION, and only an EXPIRATION ticket takes "expiration" or --asset; both are checked before
the write.

The link flags --assignee, --reviewer, --milestone, --control, --vulnerability, --playbook,
--runbook, --parent and --asset work as on create, and each excludes the key it fills. --playbook sets the
playbook of an INCIDENT ticket, or of the drill of a DRILL ticket: "type", else "drill", else the
ticket's own type says which.

` + ticketRefHelp + `

Agents and scripts pass the object as a quoted heredoc; people typing by hand redirect a file:

  oba kazan ticket update OPS-42 --reviewer b@example.com <<'EOF'
  {"status": "IN_REVIEW", "controlId": null}
  EOF
  oba kazan ticket update OPS-42 < changes.json`

func newUpdateCmd() *cobra.Command {
	var links linkFlags
	var sprintRetired, backlogRetired string
	cmd := &cobra.Command{
		Use:   "update <ticket>",
		Short: "Change the given fields of a ticket from one JSON object on stdin",
		Long:  updateHelp,
		Args:  cobra.MaximumNArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			if cmd.Flags().Changed("sprint") || cmd.Flags().Changed("backlog") {
				return ticket.ErrUpdatePlacement
			}
			return runUpdate(cmd, args, ticket.UpdateInput{Links: links.links(cmd)})
		},
	}
	links.add(cmd, false)
	f := cmd.Flags()
	f.StringVar(&sprintRetired, "sprint", "", "removed: use 'oba kazan ticket move'")
	f.StringVar(&backlogRetired, "backlog", "", "removed: use 'oba kazan ticket move'")
	_ = f.MarkHidden("sprint")
	_ = f.MarkHidden("backlog")
	cmd.SetHelpFunc(fieldHelp(updateHelp, ticket.UpdateSchema, false, helpAsSignedIn))
	return cmd
}

// runUpdate reads the object, checks it against the live update schema, and changes the ticket.
func runUpdate(cmd *cobra.Command, args []string, in ticket.UpdateInput) error {
	ref, err := ticketArg(args)
	if err != nil {
		return err
	}
	if in.Object, err = ticketObject(cmd); err != nil {
		return err
	}
	c, r, err := start(cmd)
	if err != nil {
		return err
	}
	fields, err := ticket.LoadInputFields(c, ticket.UpdateSchema)
	if err != nil {
		return err
	}
	prepared, err := ticket.PrepareUpdate(fields, in)
	if err != nil {
		return err
	}
	updated, err := ticket.Update(c, r, ref, prepared)
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Updated ticket %s: %s\n", updated.Key, updated.Title)
	return nil
}
