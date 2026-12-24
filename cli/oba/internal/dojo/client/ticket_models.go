package client

import "encoding/json"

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
	// ExpirationType and ExpiresAt are what expires on an EXPIRATION ticket and when, an RFC
	// 3339 instant; nil on every other type.
	ExpirationType *string `json:"expirationType"`
	ExpiresAt      *string `json:"expiresAt"`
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
	// Expiration is set on an EXPIRATION ticket only.
	Expiration *TicketExpiration `json:"expiration"`
	// ParentTicketID is the ticket this one is a sub-ticket of, nil for a top-level ticket.
	ParentTicketID *string `json:"parentTicketId"`
	// Version is what a full update sends back, so that a change saved meanwhile is refused
	// instead of overwritten.
	Version int64 `json:"version"`
	// Values keeps every property as the API sent it, so that a full update writes back each
	// field the update request names, including one this type does not know yet.
	Values map[string]json.RawMessage `json:"-"`
}

// UnmarshalJSON reads the typed fields and keeps every property in Values.
func (d *TicketDetail) UnmarshalJSON(data []byte) error {
	type plain TicketDetail
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	if err := json.Unmarshal(data, &typed.Values); err != nil {
		return err
	}
	*d = TicketDetail(typed)
	return nil
}

// TicketDrill is the drill of a DRILL ticket (TicketDrillResponse). The runbook fields are set on
// a PROCEDURE_TEST only; RunbookKey and RunbookTitle are also nil when the runbook was deleted.
// The playbook fields are set on a RESPONSE_EXERCISE, and on a CHAOS_EXPERIMENT that names the
// response under test; PlaybookKey and PlaybookTitle are also nil when the playbook was deleted.
// The five experiment fields, Hypothesis to Rollback, are set on a CHAOS_EXPERIMENT only.
// Scenario and SuccessCriteria fit every drill type; Outcome is nil until the drill is judged.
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
	Scenario          *string `json:"scenario"`
	SuccessCriteria   *string `json:"successCriteria"`
	Outcome           *string `json:"outcome"`
}

// TicketDrillRequest is the drill of a DRILL ticket in a create or update. The API replaces the
// stored drill with it as a whole, so IntervalMonths is always sent: null makes the drill
// one-off. RunbookID is sent for a PROCEDURE_TEST only, PlaybookID for a RESPONSE_EXERCISE and
// optionally a CHAOS_EXPERIMENT, and the five experiment fields for a CHAOS_EXPERIMENT only; the
// API refuses each on another type, so a nil one is left out. Scenario, SuccessCriteria and
// Outcome fit every type and are optional; the API sets the ticket to DONE only with an Outcome.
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
	Scenario        *string `json:"scenario,omitempty"`
	SuccessCriteria *string `json:"successCriteria,omitempty"`
	Outcome         *string `json:"outcome,omitempty"`
}

// TicketExpiration is the expiration of an EXPIRATION ticket (TicketExpirationResponse).
// ExpiresAt is an RFC 3339 instant in UTC. RenewalMonths is nil for a one-off expiry. AssetKey and
// AssetName are nil without an asset, when it was deleted, or for a guest. The previous ticket is
// the expiration ticket whose completion opened this one, the next the one this ticket's
// completion opened; each is nil when there is none.
type TicketExpiration struct {
	Type              string  `json:"type"`
	ExpiresAt         string  `json:"expiresAt"`
	FirstReminderDays int     `json:"firstReminderDays"`
	RenewalMonths     *int    `json:"renewalMonths"`
	AssetID           *string `json:"assetId"`
	AssetKey          *string `json:"assetKey"`
	AssetName         *string `json:"assetName"`
	PreviousTicketID  *string `json:"previousTicketId"`
	PreviousTicketKey *string `json:"previousTicketKey"`
	NextTicketID      *string `json:"nextTicketId"`
	NextTicketKey     *string `json:"nextTicketKey"`
}

// TicketExpirationRequest is the expiration of an EXPIRATION ticket in a create or update. The
// API replaces the stored expiration with it as a whole: a nil RenewalMonths makes it one-off and
// a nil AssetID links no asset.
type TicketExpirationRequest struct {
	Type              string  `json:"type"`
	ExpiresAt         string  `json:"expiresAt"`
	FirstReminderDays *int    `json:"firstReminderDays"`
	RenewalMonths     *int    `json:"renewalMonths"`
	AssetID           *string `json:"assetId"`
}

// TicketExpirationReminders is who was reminded of an EXPIRATION ticket's expiry, newest first,
// and the reminder steps still ahead, soonest first (TicketExpirationRemindersResponse).
type TicketExpirationReminders struct {
	Sent    []TicketSentReminder    `json:"sent"`
	Planned []TicketPlannedReminder `json:"planned"`
}

// TicketSentReminder is one reminder email. LeadDays is the step, days before the expiry and 0
// once expired; ExpiresAt is the expiry it was about, which an earlier expiry date makes differ
// from the ticket's; SentAt is when it was queued. Both are RFC 3339 instants in UTC.
// RecipientFirstName and RecipientLastName come from the profile and are nil when it has none.
type TicketSentReminder struct {
	RecipientID        string  `json:"recipientId"`
	RecipientFirstName *string `json:"recipientFirstName"`
	RecipientLastName  *string `json:"recipientLastName"`
	LeadDays           int     `json:"leadDays"`
	ExpiresAt          string  `json:"expiresAt"`
	SentAt             string  `json:"sentAt"`
}

// TicketPlannedReminder is a reminder step still ahead with the people it would go to now. DueAt
// is an RFC 3339 instant in UTC; one in the past means the next daily run sends it.
type TicketPlannedReminder struct {
	LeadDays   int                       `json:"leadDays"`
	DueAt      string                    `json:"dueAt"`
	Recipients []TicketReminderRecipient `json:"recipients"`
}

// TicketReminderRecipient is a person a planned reminder would go to. It carries no email. A
// name the profile lacks is nil.
type TicketReminderRecipient struct {
	UserID    string  `json:"userId"`
	FirstName *string `json:"firstName"`
	LastName  *string `json:"lastName"`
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

// ticketStatusRequest is the body of PUT .../tickets/{id}/status.
type ticketStatusRequest struct {
	Status string `json:"status"`
}
