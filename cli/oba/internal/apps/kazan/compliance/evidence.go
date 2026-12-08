package compliance

import (
	"errors"
	"fmt"
	"io"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// EvidenceLabel names an evidence item in command output with its key, its title and its id.
func EvidenceLabel(e client.ComplianceEvidence) string {
	return fmt.Sprintf("%s %q (%s)", guardrail.OneLine(e.Key), guardrail.OneLine(e.Title), e.ID)
}

func evidence(c *client.Client) keyed[client.ComplianceEvidence] {
	lookup := c.Unrecorded()
	return keyed[client.ComplianceEvidence]{
		kind: "evidence item", code: client.CodeComplianceEvidenceNotFound, example: "KEVD-03",
		find: func(key string) ([]client.ComplianceEvidence, error) {
			return lookup.ListComplianceEvidence(keyQuery(key))
		},
		get:   lookup.GetComplianceEvidence,
		id:    func(e client.ComplianceEvidence) string { return e.ID },
		key:   func(e client.ComplianceEvidence) string { return e.Key },
		label: EvidenceLabel,
	}
}

// ResolveEvidence reads the detail of the evidence item arg names, with its control ids and
// version: a key, such as KEVD-03, is found through the exact key filter of the evidence list; an
// id is read directly. The reads stay out of --json.
func ResolveEvidence(c *client.Client, arg string) (client.ComplianceEvidence, error) {
	return evidence(c).resolve(arg)
}

// ResolveEvidenceRow finds the evidence item arg names as ResolveEvidence does, but a key stops at
// the list row, which has no control ids and no version: for a command that needs only the id and
// key, such as one on the item's files.
func ResolveEvidenceRow(c *client.Client, arg string) (client.ComplianceEvidence, error) {
	e, _, err := evidence(c).resolveRow(arg)
	return e, err
}

// EvidenceFilter is what evidence list narrows the items to; an empty field filters nothing.
// Control is a control key, resolved exactly to the id the API filters by.
type EvidenceFilter struct {
	Search, Key, Type, Control string
	SortBy, SortDir            string
}

func (f EvidenceFilter) query() (client.ComplianceListQuery, error) {
	q := client.ComplianceListQuery{Filters: map[string]string{}}
	if err := searchFilter(q.Filters, f.Search); err != nil {
		return q, err
	}
	key, err := ParseKey(f.Key)
	if err != nil {
		return q, err
	}
	q.Filters["key"] = key
	if err := enumFilter(q.Filters, "type", f.Type, EvidenceTypes); err != nil {
		return q, err
	}
	q.SortBy, q.SortDirection, err = ParseSort(f.SortBy, f.SortDir, EvidenceSortFields)
	return q, err
}

// Check refuses a malformed filter before any call.
func (f EvidenceFilter) Check() error {
	_, err := f.query()
	return err
}

// Query checks the filter and returns the API's query, with the control resolved to its id.
func (f EvidenceFilter) Query(c *client.Client) (client.ComplianceListQuery, error) {
	q, err := f.query()
	if err != nil {
		return q, err
	}
	if strings.TrimSpace(f.Control) != "" {
		ch, err := ResolveControl(c, f.Control)
		if err != nil {
			return q, err
		}
		q.Filters["controlId"] = ch.ID
	}
	return q, nil
}

// ListEvidence reads the evidence items that match q.
func ListEvidence(c *client.Client, q client.ComplianceListQuery) ([]client.ComplianceEvidence, error) {
	return c.ListComplianceEvidence(q)
}

// PrintEvidenceList writes the items as a table, or "No evidence found." when there are none.
func PrintEvidenceList(out io.Writer, list []client.ComplianceEvidence) error {
	if len(list) == 0 {
		_, _ = fmt.Fprintln(out, "No evidence found.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KEY\tTYPE\tCOLLECTED\tVALID UNTIL\tCONTROLS\tTITLE")
	for _, e := range list {
		keys := make([]string, len(e.Controls))
		for i, ct := range e.Controls {
			keys[i] = ct.Key
		}
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\t%s\t%s\n", guardrail.OneLine(e.Key), guardrail.OneLine(e.Type),
			orDash(e.CollectedAt), orDash(e.ValidUntil), joinKeys(keys), guardrail.OneLine(e.Title))
	}
	return w.Flush()
}

// PrintEvidence writes one evidence item as labelled lines with its source and controls.
func PrintEvidence(out io.Writer, e client.ComplianceEvidence) {
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-13s %s\n", label, value)
	}
	line("Key:", guardrail.OneLine(e.Key))
	line("Title:", guardrail.OneLine(e.Title))
	line("ID:", e.ID)
	line("Type:", guardrail.OneLine(e.Type))
	switch {
	case e.PullRequestID != nil:
		line("Pull request:", pullRequestSource(e))
	case e.TicketID != nil:
		label := "Ticket:"
		if e.Type == evidenceTypeDrill {
			label = "Drill ticket:"
		}
		line(label, joinSource(*e.TicketID, deref(e.TicketKey), deref(e.TicketTitle)))
	case e.BackupRunID != nil:
		run := deref(e.BackupRunName)
		if e.BackupRunCompletedAt != nil && *e.BackupRunCompletedAt != "" {
			run = strings.TrimSpace(run + ", completed " + dates.FormatInstant(*e.BackupRunCompletedAt))
		}
		line("Backup run:", joinSource(*e.BackupRunID, run, ""))
	}
	line("Collected:", orDash(e.CollectedAt))
	if e.CollectedByID != nil {
		line("Collected by:", guardrail.PersonName(deref(e.CollectedByFirstName), deref(e.CollectedByLastName), *e.CollectedByID))
	}
	line("Valid until:", orDash(e.ValidUntil))
	if len(e.Controls) == 0 {
		line("Controls:", "-")
	} else {
		line("Controls:", "")
		for _, ct := range e.Controls {
			_, _ = fmt.Fprintf(out, "  %s  %s  %s\n", guardrail.OneLine(ct.Key), guardrail.OneLine(ct.Outcome), guardrail.OneLine(ct.Name))
		}
	}
	if e.Description != nil && *e.Description != "" {
		_, _ = fmt.Fprintf(out, "\nDescription:\n%s\n", guardrail.Sanitize(*e.Description))
	}
	if e.UpdatedAt != "" {
		_, _ = fmt.Fprintln(out)
		line("Updated:", dates.FormatInstant(e.UpdatedAt))
	}
}

// pullRequestSource names the pull request of an evidence item as owner/name#number and its title,
// such as "acme/infrastructure#207 Collect logs outside the cluster".
func pullRequestSource(e client.ComplianceEvidence) string {
	ref := deref(e.PullRequestRepository)
	if e.PullRequestNumber != nil {
		ref += fmt.Sprintf("#%d", *e.PullRequestNumber)
	}
	return joinSource(*e.PullRequestID, ref, deref(e.PullRequestTitle))
}

// joinSource is the reference and title of an evidence source on one line, or its id when the API
// sent neither, as for a source deleted since.
func joinSource(id, ref, title string) string {
	text := strings.TrimSpace(strings.TrimSpace(ref) + " " + strings.TrimSpace(title))
	if text == "" {
		return guardrail.OneLine(id)
	}
	return guardrail.OneLine(text)
}

// DeleteEvidence deletes evidence item e, found with ResolveEvidence.
func DeleteEvidence(c *client.Client, e client.ComplianceEvidence) error {
	return c.DeleteComplianceEvidence(e.ID)
}

// EvidenceLinkResult is what evidence link or unlink changed.
type EvidenceLinkResult struct {
	Controls []string
	Evidence client.ComplianceEvidence
	Changed  bool
}

// LinkEvidence adds (add true) or removes links between the evidence item arg names and the
// controls given by key, each resolved exactly. One update writes the new set with the item's other
// fields as stored and the version of the detail read first, so a change made since by someone else
// is refused, not undone; when nothing changes nothing is written.
func LinkEvidence(c *client.Client, arg string, controls []string, add bool) (EvidenceLinkResult, error) {
	if len(controls) == 0 {
		return EvidenceLinkResult{}, errors.New("name at least one --control, such as KCTL-07")
	}
	e, err := ResolveEvidence(c, arg)
	if err != nil {
		return EvidenceLinkResult{}, err
	}
	var ids, keys []string
	for _, ref := range controls {
		key, ok := controlKey(ref)
		if !ok && !userinput.IsID(strings.TrimSpace(ref)) {
			return EvidenceLinkResult{}, fmt.Errorf("%q is not a control key, such as KCTL-07, nor an id", guardrail.OneLine(ref))
		}
		if !ok {
			key = strings.TrimSpace(ref)
		}
		ch, err := ResolveControl(c, key)
		if err != nil {
			return EvidenceLinkResult{}, err
		}
		ids = append(ids, ch.ID)
		keys = append(keys, ch.Key)
	}
	next, changed := newLinks(e.ControlIDs, ids, add)
	if !changed {
		return EvidenceLinkResult{Evidence: e}, nil
	}
	updated, err := c.UpdateComplianceEvidence(e.ID, client.ComplianceEvidenceUpdateRequest{
		ComplianceEvidenceRequest: evidenceRequest(e), ControlIDs: next, Version: e.Version})
	if err != nil {
		return EvidenceLinkResult{}, explainStale(err, e.Key)
	}
	return EvidenceLinkResult{Controls: keys, Evidence: updated, Changed: true}, nil
}
