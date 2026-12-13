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
--sprint or --backlog says otherwise. A sub-ticket (--parent) lives on its parent's board and in
its parent's sprint or backlog.

--title, --type, --priority, --status and --mission-rank are required. Each --attach adds a local
file to the new ticket; the files are checked before the ticket is created.

--playbook (a playbook key, such as KPBK-01, or its id) names the playbook an INCIDENT is worked
by; it resolves to exactly one playbook of the organization or exits 2 before anything is
created, and the agent reads it with 'oba kazan playbook get'. Only INCIDENT and DRILL tickets
take it.

--vulnerability (a vulnerability key, such as KVE-07, or its id) names the vulnerability the
ticket fixes; a key resolves to exactly one vulnerability of the organization or exits 2 before
anything is created. 'oba kazan vulnerability get' lists the tickets that fix it.

A DRILL ticket needs --drill-type. A PROCEDURE_TEST needs --runbook (a runbook key, such as
KRBK-01, or its id), which resolves like --playbook; the agent working the ticket reads its
steps with 'oba kazan runbook get'. A RESPONSE_EXERCISE needs --playbook, the response it
rehearses. A CHAOS_EXPERIMENT follows no runbook and needs --hypothesis, --chaos-scope,
--allowed-faults, --abort-conditions and --rollback, none blank; its --playbook is optional and
names the response under test. A PROCEDURE_TEST takes no playbook, the other types no runbook,
and only a CHAOS_EXPERIMENT the five experiment flags; every drill flag is refused on any other
ticket type, all before any call. --interval-months (1 to 36) makes the drill recurring.
--control names the compliance control the drill proves.

With --attach and --json, the output is {"ticket": ..., "attachments": [...]}, plus
"attachmentError" when the ticket was created but its files could not be attached.

  oba kazan ticket create --title "Login crash" --type BUG --priority HIGH --status TODO \
    --mission-rank S --attach ./screenshot.png --attach ./server.log
  oba kazan ticket create --title "Restore drill" --type DRILL --priority MEDIUM --status TODO \
    --mission-rank S --drill-type PROCEDURE_TEST --runbook KRBK-03 --interval-months 6 --control KCTL-52
  oba kazan ticket create --title "Ransomware exercise" --type DRILL --priority MEDIUM --status TODO \
    --mission-rank M --drill-type RESPONSE_EXERCISE --playbook KPBK-01 --interval-months 12
  oba kazan ticket create --title "Database failover" --type DRILL --priority MEDIUM --status TODO \
    --mission-rank M --drill-type CHAOS_EXPERIMENT --hypothesis "Writes resume within 60 seconds" \
    --chaos-scope "Staging database cluster" --allowed-faults "Stop the primary node" \
    --abort-conditions "Errors above 5% for 2 minutes" --rollback "Start the primary node again"`

func newCreateCmd() *cobra.Command {
	var in ticket.CreateInput
	var storyPoints int
	var drill drillFlags
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create a ticket",
		Long:  createHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			in.StoryPoints = changedInt(cmd, "story-points", storyPoints)
			in.Drill = drill.input(cmd)
			in.Playbook = drill.playbook
			return runCreate(cmd, in)
		},
	}
	f := cmd.Flags()
	f.StringVar(&in.Title, "title", "", "ticket title (required)")
	f.StringVar(&in.Type, "type", "", "ticket type (required): "+strings.Join(ticket.Types, ", "))
	f.StringVar(&in.Priority, "priority", "", "priority (required): LOWEST, LOW, MEDIUM, HIGH, HIGHEST (all types except INCIDENT) or P1, P2, P3 (INCIDENT)")
	f.StringVar(&in.Status, "status", "", "status (required): "+strings.Join(ticket.Statuses, ", "))
	f.StringVar(&in.MissionRank, "mission-rank", "", "mission rank (required): "+strings.Join(ticket.MissionRanks, ", "))
	f.StringVar(&in.Description, "description", "", "ticket description")
	f.StringVar(&in.Assignee, "assignee", "", "assignee emails, user ids or agent names (comma separated)")
	f.StringVar(&in.Reviewer, "reviewer", "", "reviewer emails or user ids (comma separated)")
	f.StringVar(&in.Label, "label", "", "label ids (comma separated)")
	f.StringVar(&in.Project, "project", "", "project id")
	f.StringVar(&in.Sprint, "sprint", "", "sprint name ('sprint' for the running one, else the newest)")
	f.StringVar(&in.Backlog, "backlog", "", "backlog id")
	f.StringVar(&in.Milestone, "milestone", "", "milestone id or name, on this board or a related board")
	f.StringVar(&in.Control, "control", "", "compliance control the ticket implements: its key (such as KCTL-01), name or id")
	f.StringVar(&in.Vulnerability, "vulnerability", "", "vulnerability the ticket fixes: its key (such as KVE-07) or id")
	f.IntVar(&storyPoints, "story-points", 0, "story points (weight)")
	f.StringVar(&in.DueDate, "due-date", "", "due date (YYYY-MM-DD, local midnight, or an RFC 3339 timestamp)")
	f.StringVar(&in.Parent, "parent", "", "parent ticket key or id; a sub-ticket lives on its parent's board")
	f.StringVar(&in.RCA, "rca", "", "root cause analysis")
	f.StringVar(&in.LessonsLearned, "lessons-learned", "", "lessons learned")
	addDrillFlags(cmd, &drill)
	f.StringArrayVarP(&in.Attach, "attach", "a", nil, "attach a local file to the new ticket; repeat for more files (12 MB together at most)")
	return cmd
}

func runCreate(cmd *cobra.Command, in ticket.CreateInput) error {
	prepared, err := ticket.PrepareCreate(in)
	if err != nil {
		return err
	}
	warnRetiredType(cmd, prepared.RetiredType)
	c, r, err := start(cmd)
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
