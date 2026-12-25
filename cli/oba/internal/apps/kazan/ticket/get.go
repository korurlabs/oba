package ticket

import (
	"fmt"
	"io"
	"strings"
	"time"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
)

// Get reads the ticket ref names with all its fields.
func Get(c *client.Client, r *Resolver, ref string) (client.TicketDetail, error) {
	target, err := r.Ticket(ref)
	if err != nil {
		return client.TicketDetail{}, err
	}
	detail, err := c.GetTicket(target.BoardID, target.ID)
	if err != nil {
		return client.TicketDetail{}, fmt.Errorf("failed to get ticket: %w", err)
	}
	return detail, nil
}

// PrintDetails writes one ticket as labelled lines; a field the ticket lacks is left out.
func PrintDetails(out io.Writer, t client.TicketDetail) {
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%s %s\n", label, value)
	}
	line("Key:     ", cell(t.Key))
	line("Title:   ", cell(t.Title))
	line("Type:    ", t.Type)
	line("Status:  ", t.Status)
	line("Priority:", t.Priority)
	if t.Description != nil {
		line("Description:", text(*t.Description))
	}
	if len(t.Assignees) > 0 {
		line("Assignees:", people(t.Assignees))
	}
	if len(t.Reviewers) > 0 {
		line("Reviewers:", people(t.Reviewers))
	}
	if t.MissionRank != nil {
		line("Mission Rank:", *t.MissionRank)
	}
	if t.Project != nil {
		line("Project: ", cell(t.Project.Name))
	}
	if t.Sprint != nil {
		line("Sprint:  ", cell(t.Sprint.Name))
	}
	if t.Backlog != nil {
		line("Backlog: ", cell(t.Backlog.Name))
	}
	if m := t.Milestone; m != nil {
		line("Milestone:", fmt.Sprintf("%s (id %s, target %s, %s)", cell(m.Name), m.ID, m.TargetDate, m.Status))
	}
	if ctl := t.Control; ctl != nil {
		line("Control: ", fmt.Sprintf("%s %s (id %s, %s)", ctl.Key, cell(ctl.Name), ctl.ID, ctl.Outcome))
	}
	if v := t.Vulnerability; v != nil {
		line("Vulnerability:", fmt.Sprintf("%s %s (id %s, %s, %s)", cell(v.Key), cell(v.Title), v.ID, v.Severity, v.Status))
	}
	if t.PlaybookID != nil {
		line("Playbook:", linkLabel(*t.PlaybookID, t.PlaybookKey, t.PlaybookTitle))
	}
	if t.Weight != nil {
		line("Story Points:", fmt.Sprint(*t.Weight))
	}
	if t.DueDate != nil {
		line("Due Date:", dates.FormatInstant(*t.DueDate))
	}
	if len(t.Labels) > 0 {
		names := make([]string, len(t.Labels))
		for i, l := range t.Labels {
			names[i] = cell(l.Name)
		}
		line("Labels:  ", strings.Join(names, ", "))
	}
	printDrill(line, t)
	printExpiration(line, t.Expiration)
	if t.RCA != nil {
		line("RCA:", text(*t.RCA))
	}
	if t.LessonsLearned != nil {
		line("Lessons Learned:", text(*t.LessonsLearned))
	}
	line("Created: ", dates.FormatInstant(t.CreatedAt))
	line("Created By:", creatorName(t.Ticket))
}

func people(list []client.TicketPerson) string {
	names := make([]string, len(list))
	for i, p := range list {
		names[i] = personName(p)
	}
	return strings.Join(names, ", ")
}

// creatorName names whoever created the ticket: a user, or a system actor such as Alertmanager,
// which has no user record. It is empty when the API sends neither.
func creatorName(t client.Ticket) string {
	if t.CreatedBy != nil {
		return personName(*t.CreatedBy)
	}
	if t.CreatedBySystemActor != nil {
		return cell(t.CreatedBySystemActor.Name) + " (System)"
	}
	return ""
}

// printDrill writes the drill of a DRILL ticket: the drill type, the runbook of a procedure test
// and the playbook of a response exercise or chaos experiment by key and title (by id when it was
// deleted), the interval, the previous and next drill tickets of its series, and the five
// experiment fields of a chaos experiment in full, line breaks kept, and on any type its outcome,
// scenario and success criteria. A ticket without a drill
// writes nothing.
func printDrill(line func(label, value string), t client.TicketDetail) {
	d := t.Drill
	if d == nil {
		return
	}
	line("Drill Type:", cell(d.Type))
	if d.RunbookID != nil {
		line("Runbook:", linkLabel(*d.RunbookID, d.RunbookKey, d.RunbookTitle))
	}
	if d.PlaybookID != nil {
		line("Playbook:", linkLabel(*d.PlaybookID, d.PlaybookKey, d.PlaybookTitle))
	}
	if d.IntervalMonths != nil {
		line("Interval:", fmt.Sprintf("every %d months", *d.IntervalMonths))
	} else {
		line("Interval:", "one-off")
	}
	if key := ticketLink(d.PreviousTicketKey, d.PreviousTicketID); key != "" {
		line("Previous Drill:", key)
	}
	if key := ticketLink(d.NextTicketKey, d.NextTicketID); key != "" {
		line("Next Drill:", key)
	}
	if d.Outcome != nil {
		line("Outcome:", cell(*d.Outcome))
	} else {
		line("Outcome:", "not recorded")
	}
	texts := []struct {
		label string
		value *string
	}{
		{"Scenario:", d.Scenario},
		{"Success Criteria:", d.SuccessCriteria},
		{"Hypothesis:", d.Hypothesis},
		{"Scope:", d.Scope},
		{"Allowed Faults:", d.AllowedFaults},
		{"Abort Conditions:", d.AbortConditions},
		{"Rollback:", d.Rollback},
	}
	for _, f := range texts {
		if f.value != nil {
			line(f.label, text(*f.value))
		}
	}
}

// printExpiration writes the expiration of an EXPIRATION ticket: what expires, when in the local
// zone with its offset, marked once past, the lead of the first reminder, the renewal interval, the asset by key
// and name (by id when its key is not shown, as to a guest or for a deleted asset), and the
// previous and next tickets of its renewal series. A ticket without an expiration writes nothing.
func printExpiration(line func(label, value string), e *client.TicketExpiration) {
	if e == nil {
		return
	}
	line("Expiration Type:", cell(e.Type))
	line("Expires:", expiryLabel(e.ExpiresAt, dates.FormatInstantWithOffset))
	line("First Reminder:", fmt.Sprintf("%d days before", e.FirstReminderDays))
	if e.RenewalMonths != nil {
		line("Renewal:", fmt.Sprintf("every %d months", *e.RenewalMonths))
	} else {
		line("Renewal:", "one-off")
	}
	if e.AssetKey != nil {
		line("Asset:", linkLabel(*e.AssetKey, e.AssetKey, e.AssetName))
	} else if e.AssetID != nil {
		line("Asset:", *e.AssetID)
	}
	if key := ticketLink(e.PreviousTicketKey, e.PreviousTicketID); key != "" {
		line("Previous Expiration:", key)
	}
	if key := ticketLink(e.NextTicketKey, e.NextTicketID); key != "" {
		line("Next Expiration:", key)
	}
}

// expiryLabel is an expiry as format renders it, followed by "(expired)" once it is past, so
// that a lapsed renewal does not read as an upcoming one.
func expiryLabel(expiresAt string, format func(string) string) string {
	label := format(expiresAt)
	if dates.InstantPassed(expiresAt, time.Now()) {
		label += " (expired)"
	}
	return label
}

// linkLabel names a linked runbook or playbook by its key and title, which 'oba kazan runbook
// get' and 'oba kazan playbook get' take, or by its id when it was deleted.
func linkLabel(id string, key, title *string) string {
	if key == nil {
		return id + " (deleted)"
	}
	label := cell(*key)
	if title != nil {
		label += " " + cell(*title)
	}
	return label
}

// ticketLink names a linked ticket by its key, else by its id when the ticket is gone; empty when
// there is no link.
func ticketLink(key, id *string) string {
	if key != nil {
		return cell(*key)
	}
	if id != nil {
		return *id + " (deleted)"
	}
	return ""
}
