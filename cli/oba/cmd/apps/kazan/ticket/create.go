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

const createHelp = `Creates a ticket on the board --board names, else on the default board, in the backlog unless
sprintId, backlogId or --sprint says otherwise. A sub-ticket (--parent) lives on its parent's board and in
its parent's sprint or backlog.

The ticket is one JSON object on stdin, keyed by the API's field names. Each --attach adds a local
file to the new ticket; the files are checked before the ticket is created.

--playbook (a playbook key, such as KPBK-01, or its id) names the playbook an INCIDENT is worked
by; it resolves to exactly one playbook of the organization or exits 2 before anything is
created, and the agent reads it with 'oba kazan playbook get'. Only INCIDENT and DRILL tickets
take it.

--vulnerability (a vulnerability key, such as KVE-07, or its id) names the vulnerability the
ticket fixes; a key resolves to exactly one vulnerability of the organization or exits 2 before
anything is created. 'oba kazan vulnerability get' lists the tickets that fix it.

With --attach and --json, the output is {"ticket": ..., "attachments": [...]}, plus
"attachmentError" when the ticket was created but its files could not be attached.

  oba kazan ticket create --assignee ada@example.com <<'EOF'
  {"title": "Login crash", "type": "BUG", "priority": "HIGH", "status": "TODO", "missionRank": "S"}
  EOF`

func newCreateCmd() *cobra.Command {
	var links linkFlags
	var attach []string
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create a ticket",
		Long:  createHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runCreate(cmd, ticket.CreateInput{Links: links.links(cmd), Attach: attach})
		},
	}
	links.add(cmd, true)
	cmd.Flags().StringArrayVarP(&attach, "attach", "a", nil, "attach a local file to the new ticket; repeat for more files (12 MB together at most)")
	cmd.SetHelpFunc(fieldHelp(createHelp, ticket.CreateSchema, true))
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
	c, r, err := start(cmd)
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
