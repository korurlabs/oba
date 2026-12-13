package ticket

import (
	"errors"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/milestone"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// UpdateInput is the flags of ticket update; a nil field was not given and is left unchanged.
// An empty Milestone or Parent detaches the ticket from it; ClearControl detaches it from its
// control, which an empty Control does not, and ClearVulnerability from the vulnerability it
// fixes. Playbook and ClearPlaybook set or detach the playbook of an INCIDENT ticket, or of the
// drill of a DRILL ticket.
type UpdateInput struct {
	Title              *string
	Description        *string
	Type               *string
	Status             *string
	Priority           *string
	MissionRank        *string
	Project            *string
	Milestone          *string
	Control            *string
	ClearControl       bool
	Vulnerability      *string
	ClearVulnerability bool
	Playbook           *string
	ClearPlaybook      bool
	Assignee           *string
	Reviewer           *string
	Label              *string
	DueDate            *string
	RCA                *string
	LessonsLearned     *string
	Parent             *string
	StoryPoints        *int
	Percentage         *int
	Drill              DrillInput
}

// ErrUpdatePlacement refuses --sprint or --backlog on ticket update: the update cannot change a
// ticket's sprint or backlog.
var ErrUpdatePlacement = errors.New("ticket update cannot change the sprint or backlog: use 'oba kazan ticket move KEY --sprint NAME' or '--backlog'")

// ErrEmptyControl refuses an empty --control on update. Unlike --milestone "", it does not
// detach: a detach is said with --clear-control, so an unset variable in a script cannot remove
// the link by accident.
var ErrEmptyControl = errors.New("--control needs a control key, name or id; use --clear-control to detach the ticket from its control")

// ErrControlAndClear refuses --control with --clear-control: the API would clear the control and
// drop the one named, which is not what either flag asks for.
var ErrControlAndClear = errors.New("--control and --clear-control cannot be used together")

// ErrEmptyVulnerability refuses an empty --vulnerability on update: a detach is said with
// --clear-vulnerability, so that an unset variable in a script cannot remove the link by accident.
var ErrEmptyVulnerability = errors.New("--vulnerability needs a vulnerability key or id; use --clear-vulnerability to detach the ticket from its vulnerability")

// ErrVulnerabilityAndClear refuses --vulnerability with --clear-vulnerability: the API would clear
// the link and drop the vulnerability named, which is not what either flag asks for.
var ErrVulnerabilityAndClear = errors.New("--vulnerability and --clear-vulnerability cannot be used together")

// ErrPlaybookAndClear refuses --playbook with --clear-playbook, which ask for opposite things.
var ErrPlaybookAndClear = errors.New("--playbook and --clear-playbook cannot be used together")

// ErrEmptyPlaybook refuses an empty --playbook on update: a detach is said with --clear-playbook,
// so that an unset variable in a script cannot remove the playbook by accident.
var ErrEmptyPlaybook = errors.New("--playbook needs a playbook key or id; use --clear-playbook to detach the playbook")

// ErrPlaybookType refuses a playbook on a ticket type that takes none, which the API would refuse
// with KAZ_VAL_096 or KAZ_VAL_085.
var ErrPlaybookType = errors.New("--playbook and --clear-playbook apply only to an INCIDENT or a DRILL ticket")

// playbookTarget is where the --playbook or --clear-playbook of an update goes.
type playbookTarget int

const (
	// playbookUnused: neither flag was given.
	playbookUnused playbookTarget = iota
	// playbookOfIncident: the ticket's own playbook, which only an INCIDENT has.
	playbookOfIncident
	// playbookOfDrill: the playbook in the drill details of a DRILL ticket.
	playbookOfDrill
	// playbookOfStoredType: neither --type nor a drill flag says which, so the ticket's type does.
	playbookOfStoredType
)

// PreparedUpdate is an update whose flags were checked before any call.
type PreparedUpdate struct {
	in       UpdateInput
	req      client.TicketUpdateRequest
	playbook playbookTarget
	// RetiredType is set when --type TASK was taken as FEATURE.
	RetiredType bool
}

// PrepareUpdate checks the enum and date flags and refuses an update that changes nothing.
func PrepareUpdate(in UpdateInput) (PreparedUpdate, error) {
	p := PreparedUpdate{in: in}
	req := &p.req
	if in.Control != nil && in.ClearControl {
		return PreparedUpdate{}, ErrControlAndClear
	}
	if in.Control != nil && strings.TrimSpace(*in.Control) == "" {
		return PreparedUpdate{}, ErrEmptyControl
	}
	if in.ClearControl {
		detach := true
		req.ClearControl = &detach
	}
	if in.Vulnerability != nil && in.ClearVulnerability {
		return PreparedUpdate{}, ErrVulnerabilityAndClear
	}
	if in.Vulnerability != nil && strings.TrimSpace(*in.Vulnerability) == "" {
		return PreparedUpdate{}, ErrEmptyVulnerability
	}
	if in.ClearVulnerability {
		detach := true
		req.ClearVulnerability = &detach
	}
	if in.Type != nil {
		typ, retired, err := TypeValue(*in.Type)
		if err != nil {
			return PreparedUpdate{}, err
		}
		req.Type, p.RetiredType = &typ, retired
	}
	enums := []struct {
		flag    string
		value   *string
		allowed []string
		target  **string
	}{
		{"status", in.Status, Statuses, &req.Status},
		{"priority", in.Priority, Priorities, &req.Priority},
		{"mission-rank", in.MissionRank, MissionRanks, &req.MissionRank},
	}
	for _, e := range enums {
		if e.value == nil {
			continue
		}
		v, err := EnumValue(e.flag, *e.value, e.allowed)
		if err != nil {
			return PreparedUpdate{}, err
		}
		*e.target = &v
	}
	if in.DueDate != nil {
		due, err := dates.ToAPIInstant(*in.DueDate)
		if err != nil {
			return PreparedUpdate{}, err
		}
		req.DueDate = &due
	}
	req.Title, req.Description, req.ProjectID = in.Title, in.Description, in.Project
	req.RCA, req.LessonsLearned = in.RCA, in.LessonsLearned
	req.Weight, req.Percentage = in.StoryPoints, in.Percentage
	if in.Label != nil {
		req.LabelIDs = userinput.SplitCSV(*in.Label)
	}
	target, err := playbookTargetOf(in, req.Type)
	if err != nil {
		return PreparedUpdate{}, err
	}
	p.playbook = target
	if target == playbookOfDrill {
		in.Drill.Playbook, in.Drill.ClearPlaybook = in.Playbook, in.ClearPlaybook
	}
	drill, err := in.Drill.check()
	if err != nil {
		return PreparedUpdate{}, err
	}
	p.in.Drill = drill
	if !p.changes() {
		return PreparedUpdate{}, terminal.ErrNothingToUpdate
	}
	return p, nil
}

// changes reports whether the update sends anything.
func (p PreparedUpdate) changes() bool {
	in := p.in
	for _, v := range []*string{in.Title, in.Description, in.Type, in.Status, in.Priority, in.MissionRank, in.Project,
		in.Milestone, in.Control, in.Vulnerability, in.Assignee, in.Reviewer, in.Label, in.DueDate, in.RCA, in.LessonsLearned, in.Parent} {
		if v != nil {
			return true
		}
	}
	return in.ClearControl || in.ClearVulnerability || in.StoryPoints != nil || in.Percentage != nil || in.Drill.given() ||
		in.Playbook != nil || in.ClearPlaybook
}

// playbookTargetOf checks --playbook and --clear-playbook before any call and says where they go:
// by --type when it is given (typ, in the API's spelling), to the drill when another drill flag is
// given, else by the ticket's stored type, read later.
func playbookTargetOf(in UpdateInput, typ *string) (playbookTarget, error) {
	if in.Playbook == nil && !in.ClearPlaybook {
		return playbookUnused, nil
	}
	if in.Playbook != nil {
		if in.ClearPlaybook {
			return playbookUnused, ErrPlaybookAndClear
		}
		if strings.TrimSpace(*in.Playbook) == "" {
			return playbookUnused, ErrEmptyPlaybook
		}
		if err := checkPlaybookRef(*in.Playbook); err != nil {
			return playbookUnused, err
		}
	}
	switch {
	case typ != nil:
		return playbookOfType(*typ)
	case in.Drill.given():
		return playbookOfDrill, nil
	default:
		return playbookOfStoredType, nil
	}
}

// playbookOfType is where the playbook of a ticket of type typ goes; a type without a playbook is
// refused.
func playbookOfType(typ string) (playbookTarget, error) {
	switch typ {
	case typeIncident:
		return playbookOfIncident, nil
	case typeDrill:
		return playbookOfDrill, nil
	default:
		return playbookUnused, ErrPlaybookType
	}
}

// updatePlaybook sets or detaches the playbook of the update. When neither --type nor a drill flag
// said where it goes, the ticket's stored type decides: as the key lookup read it, else read
// through the resolver's client. in is returned with the drill's playbook set for a DRILL ticket.
func updatePlaybook(r *Resolver, target Target, p PreparedUpdate, req *client.TicketUpdateRequest) (UpdateInput, error) {
	in := p.in
	where := p.playbook
	if where == playbookOfStoredType {
		typ, err := storedType(r, target)
		if err != nil {
			return in, err
		}
		if where, err = playbookOfType(typ); err != nil {
			return in, fmt.Errorf("ticket %s is a %s: %w", target.Label(), cell(typ), err)
		}
		if where == playbookOfDrill {
			in.Drill.Playbook, in.Drill.ClearPlaybook = in.Playbook, in.ClearPlaybook
		}
	}
	if where != playbookOfIncident {
		return in, nil
	}
	if in.ClearPlaybook {
		detach := true
		req.ClearPlaybook = &detach
		return in, nil
	}
	id, err := playbookID(r.Client(), *in.Playbook)
	if err != nil {
		return in, err
	}
	req.PlaybookID = &id
	return in, nil
}

// storedType is the type of the ticket target names: as its key lookup read it, else read now.
func storedType(r *Resolver, target Target) (string, error) {
	if target.Found != nil && target.Found.Type != "" {
		return target.Found.Type, nil
	}
	detail, err := r.Client().GetTicket(target.BoardID, target.ID)
	if err != nil {
		return "", fmt.Errorf("failed to read the type of the ticket: %w", err)
	}
	return detail.Type, nil
}

// Update changes the given fields of the ticket ref names. c records the updated ticket for
// --json; r makes the lookups.
func Update(c *client.Client, r *Resolver, ref string, p PreparedUpdate) (client.Ticket, error) {
	target, err := r.Ticket(ref)
	if err != nil {
		return client.Ticket{}, err
	}
	req := p.req
	in := p.in
	if in.Milestone != nil {
		if strings.TrimSpace(*in.Milestone) == "" {
			detach := true
			req.ClearMilestone = &detach
		} else {
			m, err := milestone.Resolve(r.Client(), target.BoardID, *in.Milestone)
			if err != nil {
				return client.Ticket{}, err
			}
			req.MilestoneID = &m.ID
		}
	}
	if in.Control != nil {
		if req.ControlID, err = controlID(r, *in.Control); err != nil {
			return client.Ticket{}, err
		}
	}
	if in.Vulnerability != nil {
		fixes, err := resolveVulnerability(r, *in.Vulnerability)
		if err != nil {
			return client.Ticket{}, err
		}
		req.VulnerabilityID = &fixes.ID
	}
	if in.Assignee != nil {
		if req.AssigneeIDs, err = assigneeIDs(r.Client(), target.BoardID, *in.Assignee); err != nil {
			return client.Ticket{}, err
		}
	}
	if in.Reviewer != nil {
		if req.ReviewerIDs, err = peopleIDs(r.Client(), "reviewer", *in.Reviewer); err != nil {
			return client.Ticket{}, err
		}
	}
	if in.Parent != nil {
		parent := strings.TrimSpace(*in.Parent)
		if parent == "" {
			detach := true
			req.ClearParent = &detach
		} else {
			parentID, err := updateParent(r, parent, target)
			if err != nil {
				return client.Ticket{}, err
			}
			req.ParentTicketID = &parentID
		}
	}
	if in, err = updatePlaybook(r, target, p, &req); err != nil {
		return client.Ticket{}, err
	}
	if err := updateDrill(r.Client(), target, in.Drill, &req); err != nil {
		return client.Ticket{}, err
	}
	updated, err := c.UpdateTicket(target.BoardID, target.ID, req)
	if err != nil {
		return client.Ticket{}, fmt.Errorf("failed to update ticket: %w", explainAgentReviewer(err))
	}
	return updated, nil
}

// updateParent resolves the --parent of an update to a ticket id. The API looks the parent up on
// the ticket's own board, so a key of another board is refused here with a clear message rather
// than as "ticket not found" from the API. An id carries no board and is sent as given.
func updateParent(r *Resolver, ref string, child Target) (string, error) {
	parentID := ref
	if !userinput.IsID(ref) {
		parent, err := r.Ticket(ref)
		if err != nil {
			return "", fmt.Errorf("failed to resolve --parent: %w", err)
		}
		if !strings.EqualFold(parent.BoardID, child.BoardID) {
			return "", fmt.Errorf("parent %s is on another board than the ticket; a sub-ticket must be on its parent's board", ref)
		}
		parentID = parent.ID
	}
	if strings.EqualFold(parentID, child.ID) {
		return "", errors.New("a ticket cannot be its own parent")
	}
	return parentID, nil
}
