package ticket

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"strings"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/milestone"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/sprint"
	"github.com/korurlabs/oba-cli/internal/dojo/attachment"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
	"github.com/korurlabs/oba-cli/internal/shrine/organization"
)

// CreateInput is a ticket create: the one JSON object read from stdin, whose keys are the API's,
// the link flags that fill some of its ids, and the local files to attach after the create.
type CreateInput struct {
	Object map[string]json.RawMessage
	Links  Links
	Attach []string
}

// ErrParentPlacement refuses a sprint or backlog on a sub-ticket: the API places a sub-ticket in
// its parent's sprint or backlog and refuses a request that names another one.
var ErrParentPlacement = errors.New("sprintId, backlogId and --sprint cannot be given with a parent (--parent or " +
	"parentTicketId): a sub-ticket goes to its parent's sprint or backlog")

// errCreatePlaybookType refuses --playbook on a ticket type that takes no playbook, which the API
// would refuse with KAZ_VAL_096 or KAZ_VAL_085.
var errCreatePlaybookType = errors.New("--playbook applies only to an INCIDENT or a DRILL ticket")

// errRetiredType refuses the retired TASK: values go to the API as read, and the API knows only
// FEATURE.
var errRetiredType = errors.New(`"type" TASK is now FEATURE; give "type": "FEATURE"`)

// PreparedCreate is a create whose object, flags and files were checked before any call.
type PreparedCreate struct {
	links Links
	req   client.TicketCreateRequest
	files []client.AttachmentFile
}

// Created is a new ticket: as read, as the API sent it, and the outcome of its attachments.
// UploadErr is set when the ticket exists but its files could not be attached.
type Created struct {
	Ticket      client.Ticket
	Raw         json.RawMessage
	Attachments []client.Attachment
	UploadErr   error
	Files       []string
}

// PrepareCreate checks the keys of the object against fields, the link flags, the required and
// enum values and the drill, and reads the --attach files, so that a bad value or file fails
// before anything is sent. The keys are checked before the typed decode, whose case-insensitive
// match would otherwise take a misspelt key.
func PrepareCreate(fields InputFields, in CreateInput) (PreparedCreate, error) {
	if err := fields.CheckKeys(in.Object); err != nil {
		return PreparedCreate{}, err
	}
	if err := in.Links.Check(in.Object); err != nil {
		return PreparedCreate{}, err
	}
	var req client.TicketCreateRequest
	if err := decodeObject(in.Object, &req); err != nil {
		return PreparedCreate{}, err
	}
	if err := checkCreate(req, in.Links); err != nil {
		return PreparedCreate{}, err
	}
	files, err := attachment.ReadFiles(in.Attach)
	if err != nil {
		return PreparedCreate{}, err
	}
	return PreparedCreate{links: in.Links, req: req, files: files}, nil
}

// checkCreate refuses a create the API would refuse, naming the key: a missing required value, an
// enum value not in the API's spelling, a sprint or backlog beside a parent, a playbook on a type
// without one, and a drill that breaks the drill rules.
func checkCreate(req client.TicketCreateRequest, links Links) error {
	required := []struct{ key, value string }{
		{"title", req.Title}, {"type", req.Type}, {"priority", req.Priority}, {"status", req.Status}, {"missionRank", req.MissionRank},
	}
	for _, r := range required {
		if strings.TrimSpace(r.value) == "" {
			return fmt.Errorf("%q is required", r.key)
		}
	}
	if req.Type == typeTaskRetired {
		return errRetiredType
	}
	enums := []struct {
		key, value string
		allowed    []string
	}{
		{"type", req.Type, Types}, {"priority", req.Priority, Priorities}, {"status", req.Status, Statuses},
		{"missionRank", req.MissionRank, MissionRanks},
	}
	for _, e := range enums {
		if err := keyValue(e.key, e.value, e.allowed); err != nil {
			return err
		}
	}
	if (req.ParentTicketID != nil || links.Parent != nil) && (req.SprintID != nil || req.BacklogID != nil || links.Sprint != nil) {
		return ErrParentPlacement
	}
	var drillPlaybook *string
	if links.Playbook != nil {
		if err := checkPlaybookRef(*links.Playbook); err != nil {
			return err
		}
		switch req.Type {
		case typeIncident:
		case typeDrill:
			// A drill names its playbook in its drill details, where its drill type decides on it.
			drillPlaybook = links.Playbook
		default:
			return errCreatePlaybookType
		}
	}
	return checkCreateDrill(req.Type, req.Drill, links.Runbook, drillPlaybook)
}

// Create creates the prepared ticket on the selected board, or as a sub-ticket on its parent's
// board, then attaches its files. c records the created ticket for --json; r makes the lookups;
// warn receives the warnings of the attachment check.
func Create(c *client.Client, r *Resolver, p PreparedCreate, warn io.Writer) (Created, error) {
	req := p.req
	if req.Drill != nil {
		// The links resolved below are written into a copy, so that the prepared create stays as read.
		drill := *req.Drill
		req.Drill = &drill
	}
	boardID, err := createBoard(r, p.links.Parent, &req)
	if err != nil {
		return Created{}, err
	}
	if err := resolveCreateLinks(r, boardID, p.links, &req); err != nil {
		return Created{}, err
	}
	// A sub-ticket takes its parent's sprint or backlog, and the API refuses a request that also
	// names one, so its placement is left out.
	if req.ParentTicketID == nil {
		if err := place(r, boardID, p.links.Sprint, &req); err != nil {
			return Created{}, err
		}
	}
	// Last check before the step that cannot be undone.
	if err := CheckAttachmentDuplicates(r.Client(), p.files, warn); err != nil {
		return Created{}, err
	}
	created, raw, err := c.CreateTicket(boardID, req)
	if err != nil {
		return Created{}, fmt.Errorf("failed to create ticket: %w", explainAgentReviewer(err))
	}
	result := Created{Ticket: created, Raw: raw}
	if len(p.files) == 0 {
		return result, nil
	}
	for _, f := range p.files {
		result.Files = append(result.Files, f.FileName)
	}
	result.Attachments, result.UploadErr = attachment.Add(r.Client(), AttachmentEntityType, created.ID, p.files)
	return result, nil
}

// resolveCreateLinks resolves the given link flags to the ids of req. The checks before any call
// made sure that a drill exists for --runbook and for the --playbook of a DRILL ticket.
func resolveCreateLinks(r *Resolver, boardID string, links Links, req *client.TicketCreateRequest) error {
	var err error
	if links.Assignee != nil {
		if req.AssigneeIDs, err = assigneeIDs(r.Client(), boardID, *links.Assignee); err != nil {
			return err
		}
	}
	if links.Reviewer != nil {
		if req.ReviewerIDs, err = peopleIDs(r.Client(), "reviewer", *links.Reviewer); err != nil {
			return err
		}
	}
	if links.Runbook != nil {
		id, err := runbookID(r.Client(), *links.Runbook)
		if err != nil {
			return err
		}
		req.Drill.RunbookID = &id
	}
	if links.Playbook != nil {
		id, err := playbookID(r.Client(), *links.Playbook)
		if err != nil {
			return err
		}
		if req.Type == typeDrill {
			req.Drill.PlaybookID = &id
		} else {
			req.PlaybookID = &id
		}
	}
	if links.Milestone != nil {
		m, err := milestone.Resolve(r.Client(), boardID, *links.Milestone)
		if err != nil {
			return err
		}
		req.MilestoneID = &m.ID
	}
	if links.Control != nil {
		if req.ControlID, err = controlID(r, *links.Control); err != nil {
			return err
		}
	}
	if links.Vulnerability != nil {
		fixes, err := resolveVulnerability(r, *links.Vulnerability)
		if err != nil {
			return err
		}
		req.VulnerabilityID = &fixes.ID
	}
	return nil
}

// createBoard returns the board of the new ticket. A sub-ticket must be on its parent's board,
// so a --parent given by key picks the board; a parent id, as --parent or parentTicketId, carries
// no board and uses the selected board.
func createBoard(r *Resolver, parent *string, req *client.TicketCreateRequest) (string, error) {
	if parent == nil {
		return r.SelectedBoard()
	}
	target, err := r.Ticket(strings.TrimSpace(*parent))
	if err != nil {
		return "", fmt.Errorf("failed to resolve --parent: %w", err)
	}
	req.ParentTicketID = &target.ID
	return target.BoardID, nil
}

// place puts the new ticket in the sprint --sprint names, in the sprint or backlog the object
// names, or, with none, in the board's backlog.
func place(r *Resolver, boardID string, sprintName *string, req *client.TicketCreateRequest) error {
	if sprintName != nil {
		found, err := sprint.Find(r.Client(), boardID, strings.TrimSpace(*sprintName))
		if err != nil {
			return fmt.Errorf("failed to resolve sprint: %w", err)
		}
		req.SprintID = &found.ID
	}
	if req.SprintID != nil || req.BacklogID != nil {
		return nil
	}
	backlog, err := r.Client().GetBacklog(boardID)
	if err != nil {
		return fmt.Errorf("failed to find the backlog of the board: %w; give backlogId or --sprint", err)
	}
	if backlog.ID != "" {
		req.BacklogID = &backlog.ID
	}
	return nil
}

// peopleIDs resolves a comma-separated list of emails or user ids; an empty list is nil.
func peopleIDs(c *client.Client, flag, csv string) ([]string, error) {
	refs := userinput.SplitCSV(csv)
	if len(refs) == 0 {
		return nil, nil
	}
	ids, err := organization.ResolveMemberIDs(c, refs)
	if err != nil {
		return nil, fmt.Errorf("--%s: %w", flag, err)
	}
	return ids, nil
}

// controlID resolves the --control of a create or an update to the id of exactly one control
// of the organization, by its key (such as KCTL-01), name or id; empty is nil. The lookup stays
// out of --json.
func controlID(r *Resolver, ref string) (*string, error) {
	ref = strings.TrimSpace(ref)
	if ref == "" {
		return nil, nil
	}
	control, err := compliance.ResolveControl(r.Client(), ref)
	if err != nil {
		return nil, fmt.Errorf("failed to resolve --control: %w", err)
	}
	return &control.ID, nil
}
