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
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// EvidenceLabel names an evidence item in command output with its key, its title and its id.
func EvidenceLabel(e client.ComplianceEvidence) string {
	return fmt.Sprintf("%s %q (%s)", guardrail.OneLine(e.Key), guardrail.OneLine(e.Title), e.ID)
}

func evidence(c *client.Client) keyed[client.ComplianceEvidence] {
	return keyed[client.ComplianceEvidence]{
		kind: "evidence item", code: client.CodeComplianceEvidenceNotFound, example: "BW-03", list: c.Unrecorded().ListComplianceEvidence,
		id:    func(e client.ComplianceEvidence) string { return e.ID },
		key:   func(e client.ComplianceEvidence) string { return e.Key },
		label: EvidenceLabel,
	}
}

// ResolveEvidence finds the evidence item arg names: a key, such as BW-03, through the exact key
// filter of the evidence list, or an id. The read stays out of --json.
func ResolveEvidence(c *client.Client, arg string) (client.ComplianceEvidence, error) {
	return evidence(c).resolve(arg)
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
		line("Pull request:", guardrail.OneLine(*e.PullRequestID))
	case e.TicketID != nil:
		line("Ticket:", guardrail.OneLine(*e.TicketID))
	case e.BackupRunID != nil:
		line("Backup run:", guardrail.OneLine(*e.BackupRunID))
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

// EvidenceInput is an evidence item. Title, Type and CollectedAt are required. Source is the id of the pull
// request, ticket or backup run the type names; a FILE item takes no source (its files are
// attachments). Dates are YYYY-MM-DD.
type EvidenceInput struct {
	Title, Description, Type, Source string
	CollectedAt, ValidUntil          string
}

// Request checks every field before any call and builds the API body.
func (in EvidenceInput) Request() (client.ComplianceEvidenceRequest, error) {
	var problems []string
	add := func(err error) {
		if err != nil {
			problems = append(problems, err.Error())
		}
	}
	req := client.ComplianceEvidenceRequest{
		Title:       strings.TrimSpace(in.Title),
		Description: optionalTrimmed(in.Description),
	}
	add(checkRequiredText("--title", req.Title, maxTitleLength))
	add(checkLength("--description", deref(req.Description), maxMarkdownLength))
	if strings.TrimSpace(in.Type) == "" {
		problems = append(problems, "--type is required: "+strings.Join(EvidenceTypes, ", "))
	} else {
		t, err := parseEnum("type", in.Type, EvidenceTypes)
		add(err)
		req.Type = t
	}
	source := optionalTrimmed(in.Source)
	if source != nil && !userinput.IsID(*source) {
		problems = append(problems, fmt.Sprintf("--source must be the id of the %s, got %q",
			strings.ToLower(strings.ReplaceAll(req.Type, "_", " ")), guardrail.OneLine(*source)))
	}
	switch req.Type {
	case "PULL_REQUEST":
		req.PullRequestID = source
	case "TICKET":
		req.TicketID = source
	case "BACKUP_RUN":
		req.BackupRunID = source
	case "FILE":
		if source != nil {
			problems = append(problems, "a FILE item takes no --source: its files are attachments")
		}
	}
	if req.Type != "" && req.Type != "FILE" && source == nil {
		problems = append(problems, fmt.Sprintf("type %s needs --source with the id of the %s", req.Type,
			strings.ToLower(strings.ReplaceAll(req.Type, "_", " "))))
	}
	var err error
	if strings.TrimSpace(in.CollectedAt) == "" {
		problems = append(problems, "--collected-at is required, such as 2026-12-05")
	} else {
		collected, err := optionalDate("--collected-at", in.CollectedAt)
		add(err)
		req.CollectedAt = deref(collected)
	}
	req.ValidUntil, err = optionalDate("--valid-until", in.ValidUntil)
	add(err)
	if len(problems) > 0 {
		return client.ComplianceEvidenceRequest{}, errors.New(strings.Join(problems, "; "))
	}
	return req, nil
}

// CreateEvidence creates an evidence item and returns it with the key the API gave it.
func CreateEvidence(c *client.Client, in EvidenceInput) (client.ComplianceEvidence, error) {
	req, err := in.Request()
	if err != nil {
		return client.ComplianceEvidence{}, err
	}
	return c.CreateComplianceEvidence(req)
}

// EvidenceUpdate holds the fields to change; a nil field keeps its value. An empty Description,
// or ValidUntil clears it; CollectedAt cannot be cleared. A new Type needs the Source that goes with it.
type EvidenceUpdate struct {
	Title, Description, Type, Source, CollectedAt, ValidUntil *string
}

// CheckUpdate refuses an update with no field before any call.
func (u EvidenceUpdate) CheckUpdate() error {
	if u.Title == nil && u.Description == nil && u.Type == nil && u.Source == nil && u.CollectedAt == nil && u.ValidUntil == nil {
		return terminal.ErrNothingToUpdate
	}
	return nil
}

func evidenceInput(e client.ComplianceEvidence) EvidenceInput {
	source := ""
	switch {
	case e.PullRequestID != nil:
		source = *e.PullRequestID
	case e.TicketID != nil:
		source = *e.TicketID
	case e.BackupRunID != nil:
		source = *e.BackupRunID
	}
	return EvidenceInput{Title: e.Title, Description: deref(e.Description), Type: e.Type, Source: source,
		CollectedAt: deref(e.CollectedAt), ValidUntil: deref(e.ValidUntil)}
}

// Merge lays the given fields of u over in. A new type without a source drops the old source,
// which belongs to the old type.
func (u EvidenceUpdate) Merge(in EvidenceInput) EvidenceInput {
	set := func(dst *string, src *string) {
		if src != nil {
			*dst = *src
		}
	}
	if u.Type != nil && u.Source == nil && !strings.EqualFold(strings.TrimSpace(*u.Type), in.Type) {
		in.Source = ""
	}
	set(&in.Title, u.Title)
	set(&in.Description, u.Description)
	set(&in.Type, u.Type)
	set(&in.Source, u.Source)
	set(&in.CollectedAt, u.CollectedAt)
	set(&in.ValidUntil, u.ValidUntil)
	return in
}

// UpdateEvidence changes only the given fields of the evidence item arg names.
func UpdateEvidence(c *client.Client, arg string, u EvidenceUpdate) (client.ComplianceEvidence, error) {
	if err := u.CheckUpdate(); err != nil {
		return client.ComplianceEvidence{}, err
	}
	current, err := ResolveEvidence(c, arg)
	if err != nil {
		return client.ComplianceEvidence{}, err
	}
	req, err := u.Merge(evidenceInput(current)).Request()
	if err != nil {
		return client.ComplianceEvidence{}, err
	}
	return c.UpdateComplianceEvidence(current.ID, req)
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
// controls given by key, each resolved exactly. One replace call writes the new set; when nothing
// changes nothing is written.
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
	current := make([]string, len(e.Controls))
	for i, ct := range e.Controls {
		current[i] = ct.ID
	}
	next, changed := newLinks(current, ids, add)
	if !changed {
		return EvidenceLinkResult{Evidence: e}, nil
	}
	updated, err := c.SetComplianceEvidenceControls(e.ID, client.ComplianceEvidenceControlsRequest{ControlIDs: next})
	if err != nil {
		return EvidenceLinkResult{}, err
	}
	return EvidenceLinkResult{Controls: keys, Evidence: updated, Changed: true}, nil
}
