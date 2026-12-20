package client

// TicketPerson is a user on a ticket: an assignee, a reviewer or its creator. An assignee may be
// an agent; the API sends the kind fields on assignees only, so they are empty on the others.
type TicketPerson struct {
	ID        string `json:"id"`
	UserID    string `json:"userId"`
	Email     string `json:"email"`
	FirstName string `json:"firstName"`
	LastName  string `json:"lastName"`
	UserKindFields
}

// TicketSystemActor is the system actor, such as Alertmanager, that created a ticket without a
// user behind it.
type TicketSystemActor struct {
	ID   string `json:"id"`
	Name string `json:"name"`
	Type string `json:"type"`
}

// TicketNamed is the id and name the API sends for the project, sprint and backlog of a ticket.
type TicketNamed struct {
	ID   string `json:"id"`
	Name string `json:"name"`
}

// TicketBoard is the board a ticket lives on.
type TicketBoard struct {
	ID     string `json:"id"`
	Name   string `json:"name"`
	Prefix string `json:"prefix"`
}

// TicketMilestone is the milestone a ticket belongs to.
type TicketMilestone struct {
	ID         string `json:"id"`
	Name       string `json:"name"`
	Status     string `json:"status"`
	TargetDate string `json:"targetDate"`
	BoardID    string `json:"boardId"`
}

// Ticket is one ticket as the ticket lists and the lookup by key return it.
type Ticket struct {
	ID                   string             `json:"id"`
	Key                  string             `json:"key"`
	Title                string             `json:"title"`
	Status               string             `json:"status"`
	Priority             string             `json:"priority"`
	Type                 string             `json:"type"`
	Weight               *int               `json:"weight"`
	DueDate              *string            `json:"dueDate"`
	CreatedAt            string             `json:"createdAt"`
	CreatedBy            *TicketPerson      `json:"createdBy"`
	CreatedBySystemActor *TicketSystemActor `json:"createdBySystemActor"`
	Assignees            []TicketPerson     `json:"assignees"`
	Reviewers            []TicketPerson     `json:"reviewers"`
	Project              *TicketNamed       `json:"project"`
	Labels               []Label            `json:"labels"`
	Board                *TicketBoard       `json:"board"`
	Sprint               *TicketNamed       `json:"sprint"`
	Backlog              *TicketNamed       `json:"backlog"`
	Milestone            *TicketMilestone   `json:"milestone"`
	// Control is the compliance control the ticket implements. The API sends null both for a
	// ticket without a control and to a guest, who may not read compliance, and leaves it out of
	// the list of every board.
	Control *ComplianceItemControl `json:"control"`
	// Vulnerability is the vulnerability the ticket fixes. The API sends null both for a ticket
	// without one and to a guest, who may not read vulnerabilities, and leaves it out of the list
	// of every board.
	Vulnerability *TicketVulnerability `json:"vulnerability"`
	// Percentage is the ticket's progress, 0 to 100.
	Percentage int `json:"percentage"`
	// SubTickets are the sub-tickets nested under the ticket in the list.
	SubTickets []Ticket `json:"subTickets,omitempty"`
}

// TicketVulnerability is the vulnerability a ticket fixes, as the ticket shows it
// (VulnerabilitySummaryResponse).
type TicketVulnerability struct {
	ID       string `json:"id"`
	Key      string `json:"key"`
	Title    string `json:"title"`
	Severity string `json:"severity"`
	Status   string `json:"status"`
}

// TicketDetail is one ticket as GET /kazan/boards/{boardId}/tickets/{id} returns it.
type TicketDetail struct {
	Ticket
	Description    *string `json:"description"`
	RCA            *string `json:"rca"`
	LessonsLearned *string `json:"lessonsLearned"`
	MissionRank    *string `json:"missionRank"`
	// PlaybookID is the playbook an INCIDENT ticket is worked by, nil on another type or without
	// one; PlaybookKey and PlaybookTitle are also nil when the playbook was deleted. A drill's
	// playbook is in Drill.
	PlaybookID    *string `json:"playbookId"`
	PlaybookKey   *string `json:"playbookKey"`
	PlaybookTitle *string `json:"playbookTitle"`
	// Drill is set on a DRILL ticket only. The control a drill proves is Control.
	Drill *TicketDrill `json:"drill"`
	// ParentTicketID is the ticket this one is a sub-ticket of, nil for a top-level ticket.
	ParentTicketID *string `json:"parentTicketId"`
	// Version is what a full update sends back, so that a change saved meanwhile is refused
	// instead of overwritten.
	Version int64 `json:"version"`
}

// TicketDrill is the drill of a DRILL ticket (TicketDrillResponse). The runbook fields are set on
// a PROCEDURE_TEST only; RunbookKey and RunbookTitle are also nil when the runbook was deleted.
// The playbook fields are set on a RESPONSE_EXERCISE, and on a CHAOS_EXPERIMENT that names the
// response under test; PlaybookKey and PlaybookTitle are also nil when the playbook was deleted.
// The five experiment fields, Hypothesis to Rollback, are set on a CHAOS_EXPERIMENT only.
// IntervalMonths is nil for a one-off drill. The previous ticket is the drill ticket whose
// completion opened this one, the next the one this ticket's completion opened; each is nil when
// there is none.
type TicketDrill struct {
	Type              string  `json:"type"`
	RunbookID         *string `json:"runbookId"`
	RunbookKey        *string `json:"runbookKey"`
	RunbookTitle      *string `json:"runbookTitle"`
	PlaybookID        *string `json:"playbookId"`
	PlaybookKey       *string `json:"playbookKey"`
	PlaybookTitle     *string `json:"playbookTitle"`
	IntervalMonths    *int    `json:"intervalMonths"`
	PreviousTicketID  *string `json:"previousTicketId"`
	PreviousTicketKey *string `json:"previousTicketKey"`
	NextTicketID      *string `json:"nextTicketId"`
	NextTicketKey     *string `json:"nextTicketKey"`
	Hypothesis        *string `json:"hypothesis"`
	Scope             *string `json:"scope"`
	AllowedFaults     *string `json:"allowedFaults"`
	AbortConditions   *string `json:"abortConditions"`
	Rollback          *string `json:"rollback"`
}

// TicketDrillRequest is the drill of a DRILL ticket in a create or update. The API replaces the
// stored drill with it as a whole, so IntervalMonths is always sent: null makes the drill
// one-off. RunbookID is sent for a PROCEDURE_TEST only, PlaybookID for a RESPONSE_EXERCISE and
// optionally a CHAOS_EXPERIMENT, and the five experiment fields for a CHAOS_EXPERIMENT only; the
// API refuses each on another type, so a nil one is left out.
type TicketDrillRequest struct {
	Type            string  `json:"type"`
	RunbookID       *string `json:"runbookId,omitempty"`
	PlaybookID      *string `json:"playbookId,omitempty"`
	IntervalMonths  *int    `json:"intervalMonths"`
	Hypothesis      *string `json:"hypothesis,omitempty"`
	Scope           *string `json:"scope,omitempty"`
	AllowedFaults   *string `json:"allowedFaults,omitempty"`
	AbortConditions *string `json:"abortConditions,omitempty"`
	Rollback        *string `json:"rollback,omitempty"`
}

// TicketCreateRequest is the body of POST /kazan/boards/{boardId}/tickets. MissionRank is
// always sent: the API refuses a ticket without its size estimate. DueDate is an RFC 3339
// instant.
type TicketCreateRequest struct {
	Title          string   `json:"title"`
	Type           string   `json:"type"`
	Priority       string   `json:"priority"`
	Status         string   `json:"status"`
	Description    *string  `json:"description,omitempty"`
	SprintID       *string  `json:"sprintId,omitempty"`
	BacklogID      *string  `json:"backlogId,omitempty"`
	ProjectID      *string  `json:"projectId,omitempty"`
	MilestoneID    *string  `json:"milestoneId,omitempty"`
	ControlID      *string  `json:"controlId,omitempty"`
	AssigneeIDs    []string `json:"assigneeIds,omitempty"`
	ReviewerIDs    []string `json:"reviewerIds,omitempty"`
	LabelIDs       []string `json:"labelIds,omitempty"`
	ParentTicketID *string  `json:"parentTicketId,omitempty"`
	Weight         *int     `json:"weight,omitempty"`
	MissionRank    string   `json:"missionRank"`
	// PlaybookID is sent with type INCIDENT only; a drill names its playbook in Drill.
	PlaybookID     *string `json:"playbookId,omitempty"`
	RCA            *string `json:"rca,omitempty"`
	LessonsLearned *string `json:"lessonsLearned,omitempty"`
	DueDate        *string `json:"dueDate,omitempty"`
	// Drill is sent with type DRILL only; the API refuses it on any other type.
	Drill *TicketDrillRequest `json:"drill,omitempty"`
	// VulnerabilityID is the vulnerability the ticket fixes; the API refuses one that is not a
	// live vulnerability of the organization (KAZ_VAL_104).
	VulnerabilityID *string `json:"vulnerabilityId,omitempty"`
}

// TicketUpdateRequest is the body of PUT /kazan/boards/{boardId}/tickets/{id}; a nil field is
// left unchanged. It carries no sprint or backlog: placement changes go through the moves.
// ClearMilestone, ClearControl and ClearPlaybook detach the link and win over its id. PlaybookID
// and ClearPlaybook are the playbook of an INCIDENT ticket; a drill names its playbook in Drill.
type TicketUpdateRequest struct {
	Title          *string  `json:"title,omitempty"`
	Description    *string  `json:"description,omitempty"`
	Type           *string  `json:"type,omitempty"`
	Status         *string  `json:"status,omitempty"`
	Priority       *string  `json:"priority,omitempty"`
	ProjectID      *string  `json:"projectId,omitempty"`
	MilestoneID    *string  `json:"milestoneId,omitempty"`
	ClearMilestone *bool    `json:"clearMilestone,omitempty"`
	ControlID      *string  `json:"controlId,omitempty"`
	ClearControl   *bool    `json:"clearControl,omitempty"`
	PlaybookID     *string  `json:"playbookId,omitempty"`
	ClearPlaybook  *bool    `json:"clearPlaybook,omitempty"`
	ParentTicketID *string  `json:"parentTicketId,omitempty"`
	ClearParent    *bool    `json:"clearParent,omitempty"`
	Percentage     *int     `json:"percentage,omitempty"`
	Weight         *int     `json:"weight,omitempty"`
	MissionRank    *string  `json:"missionRank,omitempty"`
	RCA            *string  `json:"rca,omitempty"`
	LessonsLearned *string  `json:"lessonsLearned,omitempty"`
	DueDate        *string  `json:"dueDate,omitempty"`
	AssigneeIDs    []string `json:"assigneeIds,omitempty"`
	ReviewerIDs    []string `json:"reviewerIds,omitempty"`
	LabelIDs       []string `json:"labelIds,omitempty"`
	// Drill replaces the stored drill as a whole.
	Drill *TicketDrillRequest `json:"drill,omitempty"`
	// VulnerabilityID is the vulnerability the ticket fixes; ClearVulnerability detaches it and
	// wins over the id.
	VulnerabilityID    *string `json:"vulnerabilityId,omitempty"`
	ClearVulnerability *bool   `json:"clearVulnerability,omitempty"`
}

// TicketFullUpdateRequest is the body of PUT /kazan/boards/{boardId}/tickets/{id} as a full
// replacement: the API writes every field as sent, so nothing is omitted. A nil link or text
// clears it, an empty list clears the set, and Version is the version read, so that a change
// saved meanwhile is refused with 409. Drill is the whole drill of a DRILL ticket and nil on any
// other type. Sprint and backlog are not in it: placement changes go through the moves.
type TicketFullUpdateRequest struct {
	Title           string              `json:"title"`
	Description     *string             `json:"description"`
	Type            string              `json:"type"`
	Status          string              `json:"status"`
	Priority        string              `json:"priority"`
	ProjectID       *string             `json:"projectId"`
	MilestoneID     *string             `json:"milestoneId"`
	ControlID       *string             `json:"controlId"`
	VulnerabilityID *string             `json:"vulnerabilityId"`
	PlaybookID      *string             `json:"playbookId"`
	ParentTicketID  *string             `json:"parentTicketId"`
	Percentage      *int                `json:"percentage"`
	Weight          *int                `json:"weight"`
	MissionRank     string              `json:"missionRank"`
	RCA             *string             `json:"rca"`
	LessonsLearned  *string             `json:"lessonsLearned"`
	DueDate         *string             `json:"dueDate"`
	AssigneeIDs     []string            `json:"assigneeIds"`
	ReviewerIDs     []string            `json:"reviewerIds"`
	LabelIDs        []string            `json:"labelIds"`
	Drill           *TicketDrillRequest `json:"drill"`
	Version         int64               `json:"version"`
}

// TicketMoveRequest is the body of a move of one ticket within its own board: exactly one of
// SprintID and BacklogID is set. A move to another board is a bulk move.
type TicketMoveRequest struct {
	SprintID      *string  `json:"sprintId,omitempty"`
	BacklogID     *string  `json:"backlogId,omitempty"`
	SubTicketMode string   `json:"subTicketMode,omitempty"`
	SubTicketIDs  []string `json:"subTicketIds,omitempty"`
}

// The SubTicketMoveMode values. A move never detaches a sub-ticket: the mode only picks which
// sub-tickets go along. UNFINISHED, the API's default, takes every sub-ticket at any depth that
// is not DONE and sits where its parent was; NONE takes none; SELECTED takes exactly
// SubTicketIDs.
const (
	SubTicketModeNone       = "NONE"
	SubTicketModeUnfinished = "UNFINISHED"
	SubTicketModeSelected   = "SELECTED"
)

// The TicketRelocationAction values a bulk move takes.
const (
	RelocationMoveToBacklog = "MOVE_TO_BACKLOG"
	RelocationMoveToSprint  = "MOVE_TO_SPRINT"
)

// TicketBulkMoveRequest is the body of POST /kazan/boards/{boardId}/tickets/bulk-move. The
// backlog is always the one of the board in the path, so the request names none.
type TicketBulkMoveRequest struct {
	TicketIDs      []string `json:"ticketIds"`
	Action         string   `json:"action"`
	TargetSprintID *string  `json:"targetSprintId,omitempty"`
	TargetBoardID  *string  `json:"targetBoardId,omitempty"`
	SubTicketMode  string   `json:"subTicketMode,omitempty"`
	SubTicketIDs   []string `json:"subTicketIds,omitempty"`
}

// TicketBulkMoveResult is the result of a bulk move. MilestoneClearedTicketKeys lists the tickets
// that lost their milestone because the target board is not related to the milestone's board.
type TicketBulkMoveResult struct {
	MovedCount                 int      `json:"movedCount"`
	MilestoneClearedTicketKeys []string `json:"milestoneClearedTicketKeys"`
}

// ticketOrderRequest is the body of PUT .../tickets/{id}/order. The API takes the sprint or
// backlog from the ticket itself.
type ticketOrderRequest struct {
	Order int `json:"order"`
}
