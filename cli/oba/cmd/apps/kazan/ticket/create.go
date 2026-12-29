package ticket

import (
	"encoding/json"
	"errors"
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/ticket"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const createHelp = `Creates one ticket from one JSON object on stdin, on the board --board names, else on the default
board, in the backlog unless sprintId, backlogId or --sprint says otherwise. A sub-ticket (--parent
or parentTicketId) lives on its parent's board and in its parent's sprint or backlog. A cloud run
normally has no stored default board, so give --board there, or --parent with a key.

The keys are the API's field names and the values go to the API unchanged; a key the API does not
know, in the ticket or in its drill, is refused before anything is sent. title, type, priority,
status and missionRank are required, and type, priority, status and missionRank take the API's
spelling (TASK is now FEATURE). dueDate is an RFC 3339 instant, such as 2027-01-31T17:00:00+01:00.

A DRILL ticket needs "drill" with its "type". A PROCEDURE_TEST needs its runbook and a
RESPONSE_EXERCISE its playbook; a CHAOS_EXPERIMENT follows no runbook and needs hypothesis, scope,
allowedFaults, abortConditions and rollback, none blank, and may name the playbook under test.
Every drill type also takes scenario (what it rehearses), successCriteria (when it passed) and
outcome (PASSED, PARTIALLY_PASSED or FAILED), without which a drill cannot be DONE.
intervalMonths (1 to 36) makes the drill recurring, null one-off. "drill" and --runbook on any
other type, and --playbook on a type but INCIDENT and DRILL, are refused. An EXPIRATION ticket
needs "expiration" with its "type" (CERTIFICATE, DOMAIN, CREDENTIAL, SUBSCRIPTION, LICENSE,
CONTRACT, WARRANTY or OTHER), "expiresAt" (an RFC 3339 instant with Z or an offset, sent in
UTC) and "firstReminderDays" (1 to 365); "renewalMonths" (1 to 120) makes it recurring, null
one-off. "expiration" and --asset on any other type are refused. All of this is checked before any call.

These flags name another record by key, name or e-mail and fill its id; each is resolved before
anything is created, a key that matches nothing exits 2, and each excludes the key it fills:
--assignee and --reviewer (assigneeIds, reviewerIds), --milestone (milestoneId), --control
(controlId), --vulnerability (vulnerabilityId), --playbook (playbookId of an INCIDENT,
drill.playbookId of a DRILL), --runbook (drill.runbookId), --parent (parentTicketId; a key also
picks the board), --sprint (sprintId) and --asset (expiration.assetId). An empty flag is refused. The agent working the ticket
reads a playbook with 'oba kazan playbook get' and a runbook with 'oba kazan runbook get'.

Each --attach adds a local file to the new ticket; the files are checked before the ticket is
created. With --attach and --json, the output is {"ticket": ..., "attachments": [...]}, plus
"attachmentError" when the ticket was created but its files could not be attached.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan ticket create --assignee ada@example.com --attach ./screenshot.png <<'EOF'
  {"title": "Login crash", "type": "BUG", "priority": "HIGH", "status": "TODO", "missionRank": "S"}
  EOF
  oba kazan ticket create --runbook KRBK-03 --control KCTL-52 <<'EOF'
  {"title": "Restore drill", "type": "DRILL", "priority": "MEDIUM", "status": "TODO", "missionRank": "S",
   "drill": {"type": "PROCEDURE_TEST", "intervalMonths": 6}}
  EOF
  oba kazan ticket create --asset KAST-03 <<'EOF'
  {"title": "Renew wildcard certificate", "type": "EXPIRATION", "priority": "HIGH", "status": "TODO",
   "missionRank": "S", "expiration": {"type": "CERTIFICATE", "expiresAt": "2027-03-31T23:59:59+02:00",
   "firstReminderDays": 90, "renewalMonths": 12}}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at the
prompt lands in the shell history:

  oba kazan ticket create < ticket.json`

func newCreateCmd() *cobra.Command {
	var links linkFlags
	var attach []string
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create a ticket from one JSON object on stdin and its link flags",
		Long:  createHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runCreate(cmd, ticket.CreateInput{Links: links.links(cmd), Attach: attach})
		},
	}
	links.add(cmd, true)
	cmd.Flags().StringArrayVarP(&attach, "attach", "a", nil, "attach a local file to the new ticket; repeat for more files (12 MB together at most)")
	cmd.SetHelpFunc(fieldHelp(createHelp, ticket.CreateSchema, true, helpAsAgentSession))
	return cmd
}

// runCreate reads the object, checks it against the live create schema and the rules of the
// ticket type, resolves the link flags and creates the ticket.
func runCreate(cmd *cobra.Command, in ticket.CreateInput) error {
	obj, err := ticketObject(cmd)
	if err != nil {
		return err
	}
	in.Object = obj
	c, r, err := startAsAgentSession(cmd)
	if err != nil {
		return err
	}
	fields, err := ticket.LoadInputFields(c, ticket.CreateSchema)
	if err != nil {
		return err
	}
	prepared, err := ticket.PrepareCreate(fields, in)
	if err != nil {
		return err
	}
	created, err := ticket.Create(c, r, prepared, cmd.ErrOrStderr())
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	_, _ = fmt.Fprintf(out, "Created ticket %s: %s\n", created.Ticket.Key, created.Ticket.Title)
	if len(created.Files) == 0 {
		return nil
	}
	if jsonout.Enabled() {
		if err := setCreateResult(created); err != nil {
			// The upload error is the cause the user needs; the encoding error must not hide it.
			return errors.Join(created.UploadErr, err)
		}
	}
	if created.UploadErr == nil {
		names := make([]string, len(created.Attachments))
		for i, a := range created.Attachments {
			names[i] = a.FileName
		}
		_, _ = fmt.Fprintf(out, "Attached %d file(s): %s\n", len(created.Attachments), strings.Join(names, ", "))
		return nil
	}
	// The ticket exists and only the upload failed: say so on stderr, since stdout may be read
	// as JSON, and keep the exit code non-zero.
	errOut := cmd.ErrOrStderr()
	_, _ = fmt.Fprintf(errOut, "Ticket %s WAS created and is not lost: only the attachment upload failed.\n", created.Ticket.Key)
	_, _ = fmt.Fprintf(errOut, "Not attached (%d): %s\n", len(created.Files), strings.Join(created.Files, ", "))
	return fmt.Errorf("ticket %s created, but uploading its attachments failed: %w", created.Ticket.Key, created.UploadErr)
}

// createResult is the --json result of a create with attachments.
type createResult struct {
	Ticket          json.RawMessage     `json:"ticket"`
	Attachments     []client.Attachment `json:"attachments"`
	AttachmentError *attachmentError    `json:"attachmentError,omitempty"`
}

type attachmentError struct {
	Message string   `json:"message"`
	Files   []string `json:"files"`
}

func setCreateResult(created ticket.Created) error {
	result := createResult{Ticket: created.Raw, Attachments: created.Attachments}
	if result.Attachments == nil {
		result.Attachments = []client.Attachment{}
	}
	if created.UploadErr != nil {
		result.AttachmentError = &attachmentError{Message: created.UploadErr.Error(), Files: created.Files}
	}
	encoded, err := json.Marshal(result)
	if err != nil {
		return fmt.Errorf("failed to encode the JSON output: %w", err)
	}
	return jsonresult.SetPartial(encoded)
}
