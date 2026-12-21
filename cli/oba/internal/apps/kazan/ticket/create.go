package ticket

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"maps"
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
var ErrParentPlacement = errors.New("sprintId, backlogId and --sprint cannot be given with a parent (--parent or parentTicketId): a sub-ticket goes to its parent's sprint or backlog")

// errCreatePlaybookType refuses --playbook on a type without one, as the API does (KAZ_VAL_096, KAZ_VAL_085).
var errCreatePlaybookType = errors.New("--playbook applies only to an INCIDENT or a DRILL ticket")

// errRetiredType refuses the retired TASK: values go to the API as read, and it knows only FEATURE.
var errRetiredType = errors.New(`"type" TASK is now FEATURE; give "type": "FEATURE"`)

// PreparedCreate is a create whose object, flags and files were checked before any call.
type PreparedCreate struct {
	obj   map[string]json.RawMessage
	links Links
	req   Checked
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

// PrepareCreate checks the object's keys against fields, the link flags, the values and the drill,
// and reads the --attach files, so that a bad value or file fails before anything is sent. The keys
// are checked before the typed decode, which matches keys case-insensitively and only serves the checks.
func PrepareCreate(fields InputFields, in CreateInput) (PreparedCreate, error) {
	if err := fields.CheckKeys(in.Object); err != nil {
		return PreparedCreate{}, err
	}
	if err := in.Links.Check(in.Object); err != nil {
		return PreparedCreate{}, err
	}
	req, err := DecodeChecked(in.Object)
	if err != nil {
		return PreparedCreate{}, err
	}
	if err := checkCreate(req, in.Links); err != nil {
		return PreparedCreate{}, err
	}
	files, err := attachment.ReadFiles(in.Attach)
	if err != nil {
		return PreparedCreate{}, err
	}
	return PreparedCreate{obj: in.Object, links: in.Links, req: req, files: files}, nil
}

// checkCreate refuses a create the API would refuse, naming the key: a missing required value, an
// enum value not in the API's spelling, a sprint or backlog beside a parent, a playbook on a type
// without one, a drill that breaks the drill rules and an expiration that breaks its own.
func checkCreate(req Checked, links Links) error {
	for i, value := range []*string{req.Title, req.Type, req.Priority, req.Status, req.MissionRank} {
		if value == nil || strings.TrimSpace(*value) == "" {
			return fmt.Errorf("%q is required", []string{"title", "type", "priority", "status", "missionRank"}[i])
		}
	}
	if *req.Type == typeTaskRetired {
		return errRetiredType
	}
	enums := []struct {
		key, value string
		allowed    []string
	}{
		{"type", *req.Type, Types}, {"priority", *req.Priority, Priorities}, {"status", *req.Status, Statuses},
		{"missionRank", *req.MissionRank, MissionRanks},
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
		switch *req.Type {
		case typeIncident:
		case typeDrill:
			// A drill names its playbook in its drill details, where its drill type decides on it.
			drillPlaybook = links.Playbook
		default:
			return errCreatePlaybookType
		}
	}
	if err := checkCreateDrill(*req.Type, req.Drill, links.Runbook, drillPlaybook); err != nil {
		return err
	}
	return checkExpiration(*req.Type, req.Expiration, links.Asset)
}

// Create creates the prepared ticket on the selected board, or as a sub-ticket on its parent's
// board, then attaches its files. c records the created ticket for --json; r makes the lookups;
// warn receives the warnings of the attachment check.
func Create(c *client.Client, r *Resolver, p PreparedCreate, warn io.Writer) (Created, error) {
	// The object goes as read, so that every key the live schema accepts reaches the API.
	body := maps.Clone(p.obj)
	drill, _ := nestedObject(body, keyDrill)
	boardID, err := createBoard(r, p.links.Parent, body)
	if err != nil {
		return Created{}, err
	}
	if err := resolveCreateLinks(r, boardID, p.links, body, drill); err != nil {
		return Created{}, err
	}
	if drill != nil {
		body[keyDrill] = rawJSON(drill)
	}
	if p.links.Asset != nil {
		// The checks before any call made sure that --asset comes with an expiration object.
		expiration, _ := nestedObject(body, keyExpiration)
		id, err := assetID(r, *p.links.Asset)
		if err != nil {
			return Created{}, err
		}
		expiration["assetId"] = rawJSON(id)
		body[keyExpiration] = rawJSON(expiration)
	}
	utcExpiresAt(body)
	// A sub-ticket takes its parent's sprint or backlog, and the API refuses a request that also
	// names one, so its placement is left out.
	if p.links.Parent == nil && p.req.ParentTicketID == nil {
		if err := place(r, boardID, p.links.Sprint, p.req, body); err != nil {
			return Created{}, err
		}
	}
	// Last check before the step that cannot be undone.
	if err := CheckAttachmentDuplicates(r.Client(), p.files, warn); err != nil {
		return Created{}, err
	}
	created, raw, err := c.CreateTicket(boardID, body)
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

// resolveCreateLinks writes the ids of the given link flags into body, and into drill. The checks
// before any call made sure that only a DRILL ticket has a drill, and has one for --runbook.
func resolveCreateLinks(r *Resolver, boardID string, links Links, body, drill map[string]json.RawMessage) error {
	if links.Assignee != nil {
		ids, err := assigneeIDs(r.Client(), boardID, *links.Assignee)
		if err != nil {
			return err
		}
		body["assigneeIds"] = rawJSON(ids)
	}
	if links.Reviewer != nil {
		ids, err := peopleIDs(r.Client(), "reviewer", *links.Reviewer)
		if err != nil {
			return err
		}
		body["reviewerIds"] = rawJSON(ids)
	}
	if links.Runbook != nil {
		id, err := runbookID(r.Client(), *links.Runbook)
		if err != nil {
			return err
		}
		drill["runbookId"] = rawJSON(id)
	}
	if links.Playbook != nil {
		id, err := playbookID(r.Client(), *links.Playbook)
		if err != nil {
			return err
		}
		if drill != nil {
			drill["playbookId"] = rawJSON(id)
		} else {
			body["playbookId"] = rawJSON(id)
		}
	}
	if links.Milestone != nil {
		m, err := milestone.Resolve(r.Client(), boardID, *links.Milestone)
		if err != nil {
			return err
		}
		body["milestoneId"] = rawJSON(m.ID)
	}
	if links.Control != nil {
		id, err := controlID(r, *links.Control)
		if err != nil {
			return err
		}
		body["controlId"] = rawJSON(id)
	}
	if links.Vulnerability != nil {
		fixes, err := resolveVulnerability(r, *links.Vulnerability)
		if err != nil {
			return err
		}
		body["vulnerabilityId"] = rawJSON(fixes.ID)
	}
	return nil
}

// createBoard returns the board of the new ticket. A sub-ticket must be on its parent's board,
// so a parent given by key picks the board; a parent id carries no board and uses the selected
// board.
func createBoard(r *Resolver, parent *string, body map[string]json.RawMessage) (string, error) {
	if parent == nil {
		return r.SelectedBoard()
	}
	target, err := r.Ticket(strings.TrimSpace(*parent))
	if err != nil {
		return "", fmt.Errorf("failed to resolve --parent: %w", err)
	}
	body["parentTicketId"] = rawJSON(target.ID)
	return target.BoardID, nil
}

// place puts the new ticket in the sprint --sprint names, in the sprint or backlog req names, or,
// with none, in the board's backlog, writing it into body.
func place(r *Resolver, boardID string, sprintName *string, req Checked, body map[string]json.RawMessage) error {
	if sprintName != nil {
		found, err := sprint.Find(r.Client(), boardID, strings.TrimSpace(*sprintName))
		if err != nil {
			return fmt.Errorf("failed to resolve sprint: %w", err)
		}
		body["sprintId"] = rawJSON(found.ID)
		return nil
	}
	if req.SprintID != nil || req.BacklogID != nil {
		return nil
	}
	backlog, err := r.Client().GetBacklog(boardID)
	if err != nil {
		return fmt.Errorf("failed to find the backlog of the board: %w; give backlogId or --sprint", err)
	}
	if backlog.ID != "" {
		body["backlogId"] = rawJSON(backlog.ID)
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
