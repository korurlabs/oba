package compliance

import (
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"regexp"
	"sort"
	"strconv"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// The evidence types an import row may have.
const (
	evidenceTypePullRequest = "PULL_REQUEST"
	evidenceTypeTicket      = "TICKET"
	evidenceTypeDrill       = "DRILL"
	evidenceTypeBackupRun   = "BACKUP_RUN"
	evidenceTypeFile        = "FILE"
)

// evidenceFileAddHint is the command that attaches the files of a FILE item, which an import
// cannot carry: a file can only be uploaded once the item exists.
const evidenceFileAddHint = "oba kazan compliance evidence file add <key> --file <path>"

// pullRequestSharePageSize is the largest page of the PR channel's shares the API serves.
const pullRequestSharePageSize = 50

var evidenceColumns = []csvColumn{
	{Name: "key", Aliases: []string{"kalkan_id", "evidence_key"}, Required: true},
	{Name: "title", Required: true},
	{Name: "description"},
	{Name: "type", Required: true},
	{Name: "source_ref", Aliases: []string{"source"}},
	{Name: "collected_at", Required: true},
	{Name: "valid_until"},
	{Name: "controls", Aliases: []string{"kctl_hints", "control_keys"}},
}

// pullRequestURLPattern is the web address of a GitHub pull request, such as
// https://github.com/acme/infrastructure/pull/207; pullRequestRefPattern the short form
// acme/infrastructure#207.
var (
	pullRequestURLPattern = regexp.MustCompile(`^https?://github\.com/([^/\s]+/[^/\s]+)/pull/([0-9]+)/?$`)
	pullRequestRefPattern = regexp.MustCompile(`^([^/\s#]+/[^/\s#]+)#([0-9]+)$`)
	// ticketKeyPattern is a ticket key: the board prefix, a dash and the number, such as OPS-42.
	ticketKeyPattern = regexp.MustCompile(`^[A-Z][A-Z0-9_]*-[0-9]+$`)
)

// EvidenceRow is one line of an evidence import file. KalkanKey is the item's key in Kalkan, such
// as BW-03. Source names the pull request, ticket or backup run of the type; for FILE it is the
// file's own description of where the proof lies, shown in the plan and never sent. HasControls is
// false when the file has no controls column, so that the import leaves the control links alone.
type EvidenceRow struct {
	Line        int
	KalkanKey   string
	Title       string
	Description string
	Type        string
	Source      string
	CollectedAt string
	ValidUntil  string
	Controls    []string
	HasControls bool
}

// ParseEvidenceFile reads an evidence import file (RFC 4180, Markdown fields quoted and newlines
// allowed) with the columns key (or kalkan_id), title, description, type, source_ref,
// collected_at, valid_until and controls (or kctl_hints), in any order, one item per line. key
// holds the Kalkan key (BW-03); controls a ;-separated list of control keys (KCTL-06). Other
// columns are ignored. It checks the layout only; ValidateEvidenceImport checks the values.
func ParseEvidenceFile(r io.Reader) ([]EvidenceRow, error) {
	records, err := readCSV(r, "evidence", evidenceColumns)
	if err != nil {
		return nil, err
	}
	rows := make([]EvidenceRow, 0, len(records))
	for _, rec := range records {
		_, hasControls := rec.Values["controls"]
		rows = append(rows, EvidenceRow{
			Line:        rec.Line,
			KalkanKey:   strings.ToUpper(rec.get("key")),
			Title:       rec.get("title"),
			Description: rec.get("description"),
			Type:        rec.get("type"),
			Source:      rec.get("source_ref"),
			CollectedAt: rec.get("collected_at"),
			ValidUntil:  rec.get("valid_until"),
			Controls:    upper(splitList(rec.get("controls"))),
			HasControls: hasControls,
		})
	}
	return rows, nil
}

// EvidenceImportItem is what the import does to one evidence item, with its control link changes.
// FilesToAttach is true for a FILE item the run creates: it is created without files, which are
// attached afterwards with evidence file add.
type EvidenceImportItem struct {
	ImportItem
	Type            string   `json:"type"`
	Source          string   `json:"source,omitempty"`
	ControlsAdded   []string `json:"controlsAdded"`
	ControlsRemoved []string `json:"controlsRemoved"`
	FilesToAttach   bool     `json:"filesToAttach"`
	request         client.ComplianceEvidenceRequest
	fieldsChanged   bool
	controlIDs      []string
	setControls     bool
}

// EvidenceImportPlan is the import of one evidence file, in ascending number of the Kalkan keys.
type EvidenceImportPlan struct {
	Items []EvidenceImportItem `json:"items"`
}

func (p EvidenceImportPlan) importItems() []ImportItem {
	out := make([]ImportItem, len(p.Items))
	for i, it := range p.Items {
		out[i] = it.ImportItem
	}
	return out
}

// Counts sums the plan per action.
func (p EvidenceImportPlan) Counts() ImportCounts { return countItems(p.importItems()) }

// Writes is the number of evidence items the plan writes.
func (p EvidenceImportPlan) Writes() int {
	n := p.Counts()
	return n.Create + n.Update
}

// EvidenceImportReport is the --json result of evidence import.
type EvidenceImportReport struct {
	DryRun  bool                 `json:"dryRun"`
	Applied int                  `json:"applied"`
	Counts  ImportCounts         `json:"counts"`
	Items   []EvidenceImportItem `json:"items"`
}

// Report is the --json result of the plan; applied is the number of items written.
func (p EvidenceImportPlan) Report(dryRun bool, applied int) EvidenceImportReport {
	return EvidenceImportReport{DryRun: dryRun, Applied: applied, Counts: p.Counts(), Items: p.Items}
}

// EvidenceImportData is what an evidence file is checked against: the evidence items and controls
// of the organization, the PR channel's shares (read only when a row is a pull request), and the
// tickets the rows name, found by exact key (a key absent from the map was not found).
type EvidenceImportData struct {
	Evidence     []client.ComplianceEvidence
	Controls     []client.ComplianceControlListItem
	PullRequests []client.PullRequestShare
	Tickets      map[string]client.Ticket
}

// ValidateEvidenceImport checks every row and returns the plan. A row with a malformed or repeated
// Kalkan key, an invalid value, a validity that ends before the collection, a control key no
// control has, or a source the dry run cannot find refuses the whole file with every problem
// listed, as does a missing item whose title an existing item or an earlier new row has (trimmed,
// case ignored). Kalkan keys are not kept: a row is the existing item whose description notes
// "Kalkan: <key>", and is otherwise created with the next Kazan key and that note. A pull request
// is named by its GitHub address or as owner/name#number and found among the PR channel's shares; a
// ticket by its key, of type DRILL for DRILL evidence; a backup run by its id, which only the API
// checks. Each item gets exactly the fields of its row, and exactly its controls when the file has
// that column.
func ValidateEvidenceImport(rows []EvidenceRow, d EvidenceImportData) (EvidenceImportPlan, error) {
	plan := EvidenceImportPlan{Items: []EvidenceImportItem{}}
	imported := newKalkanIndex(d.Evidence,
		func(e client.ComplianceEvidence) *string { return e.Description },
		func(e client.ComplianceEvidence) string { return e.Key })
	titles := newNewNameGuard()
	for _, e := range d.Evidence {
		titles.add(e.Title, e.Key)
	}
	controlByKey := map[string]client.ComplianceControlListItem{}
	for _, ct := range d.Controls {
		controlByKey[strings.ToUpper(ct.Key)] = ct
	}
	var problems []string
	seen := map[string]int{}
	for _, row := range rows {
		var rowProblems []string
		bad := func(format string, args ...any) {
			rowProblems = append(rowProblems, fmt.Sprintf(format, args...))
		}
		number, ok := kalkanNumber(row.KalkanKey)
		if !ok {
			problems = append(problems, fmt.Sprintf("line %d: %q is not a Kalkan evidence key, such as BW-03",
				row.Line, guardrail.OneLine(row.KalkanKey)))
			continue
		}
		if first, dup := seen[row.KalkanKey]; dup {
			problems = append(problems, fmt.Sprintf("line %d: %s is already on line %d", row.Line, row.KalkanKey, first))
			continue
		}
		seen[row.KalkanKey] = row.Line
		req, err := evidenceRowRequest(row)
		if err != nil {
			bad("%s", err)
		}
		if req.Type != "" {
			if err := resolveEvidenceSource(&req, row.Source, d); err != nil {
				bad("%s", err)
			}
		}
		var controlIDs, controlKeys []string
		wanted := map[string]bool{}
		for _, ref := range row.Controls {
			key, ok := controlKey(ref)
			if !ok {
				bad("%q is not a control key, such as KCTL-07", guardrail.OneLine(ref))
				continue
			}
			ct, found := controlByKey[key]
			if !found {
				bad("control %s not found in this organization", key)
				continue
			}
			if !wanted[ct.ID] {
				wanted[ct.ID] = true
				controlIDs = append(controlIDs, ct.ID)
				controlKeys = append(controlKeys, ct.Key)
			}
		}
		if len(rowProblems) > 0 {
			problems = append(problems, fmt.Sprintf("line %d: %s: %s", row.Line, row.KalkanKey, strings.Join(rowProblems, "; ")))
			continue
		}
		it := EvidenceImportItem{
			ImportItem: ImportItem{Line: row.Line, KalkanKey: row.KalkanKey, Name: req.Title, Changed: []string{},
				number: number},
			Type: req.Type, Source: row.Source, ControlsAdded: []string{}, ControlsRemoved: []string{}, request: req,
		}
		current, exists, ambiguous := imported.find(row.KalkanKey)
		if ambiguous != "" {
			problems = append(problems, fmt.Sprintf("line %d: %s", row.Line, ambiguous))
			continue
		}
		if !exists {
			if p := titles.check(row.Line, req.Title, row.KalkanKey); p != "" {
				problems = append(problems, p)
				continue
			}
		}
		if exists {
			it.ID = current.ID
			it.Key = current.Key
			it.Changed = evidenceChanges(evidenceRequest(current), req)
			it.fieldsChanged = len(it.Changed) > 0
		}
		if row.HasControls {
			it.controlIDs = controlIDs
			it.ControlsAdded, it.ControlsRemoved = evidenceControlChanges(current.Controls, controlIDs, controlKeys)
			it.setControls = len(it.ControlsAdded) > 0 || len(it.ControlsRemoved) > 0
		}
		switch {
		case !exists:
			it.Action = ActionCreate
			it.FilesToAttach = req.Type == evidenceTypeFile
		case it.fieldsChanged || it.setControls:
			it.Action = ActionUpdate
			if it.setControls {
				it.Changed = append(it.Changed, "controls")
			}
		default:
			it.Action = ActionUnchanged
		}
		plan.Items = append(plan.Items, it)
	}
	if len(problems) > 0 {
		return EvidenceImportPlan{}, &ImportError{What: "evidence", Problems: problems}
	}
	sort.SliceStable(plan.Items, func(i, j int) bool { return plan.Items[i].number < plan.Items[j].number })
	return plan, nil
}

// evidenceRowRequest checks the fields of a row and returns its request without the source id,
// with the Kalkan note appended to the description. Every problem is reported at once.
func evidenceRowRequest(row EvidenceRow) (client.ComplianceEvidenceRequest, error) {
	var problems []string
	add := func(err error) {
		if err != nil {
			problems = append(problems, err.Error())
		}
	}
	description := withKalkanNote(row.Description, row.KalkanKey)
	req := client.ComplianceEvidenceRequest{Title: strings.TrimSpace(row.Title), Description: &description}
	add(checkRequiredText("title", req.Title, maxTitleLength))
	add(checkLength("description", description, maxMarkdownLength))
	if strings.TrimSpace(row.Type) == "" {
		problems = append(problems, "type is required")
	} else {
		v, err := parseEnum("type", row.Type, EvidenceTypes)
		add(err)
		req.Type = v
	}
	if strings.TrimSpace(row.CollectedAt) == "" {
		problems = append(problems, "collected_at is required")
	} else if day, err := dates.ToAPIDate(row.CollectedAt); err != nil {
		add(fmt.Errorf("collected_at: %w", err))
	} else {
		req.CollectedAt = day
	}
	validUntil, err := optionalDate("valid_until", row.ValidUntil)
	add(err)
	req.ValidUntil = validUntil
	// YYYY-MM-DD days compare as text in calendar order.
	if validUntil != nil && req.CollectedAt != "" && *validUntil < req.CollectedAt {
		problems = append(problems, fmt.Sprintf("valid_until %s is before collected_at %s", *validUntil, req.CollectedAt))
	}
	if len(problems) > 0 {
		return req, errors.New(strings.Join(problems, "; "))
	}
	return req, nil
}

// resolveEvidenceSource sets the source id the type of req names from the row's source_ref, or
// returns why it cannot: a missing or malformed reference, or a pull request or ticket the
// organization does not have. A FILE item takes no source id.
func resolveEvidenceSource(req *client.ComplianceEvidenceRequest, ref string, d EvidenceImportData) error {
	ref = strings.TrimSpace(ref)
	if req.Type == evidenceTypeFile {
		return nil
	}
	if ref == "" {
		return fmt.Errorf("type %s needs the source in source_ref", req.Type)
	}
	switch req.Type {
	case evidenceTypePullRequest:
		share, err := findPullRequestShare(d.PullRequests, ref)
		if err != nil {
			return err
		}
		req.PullRequestID = &share.ID
	case evidenceTypeTicket, evidenceTypeDrill:
		key, ok := evidenceTicketKey(ref)
		if !ok {
			return fmt.Errorf("source %q is not a ticket key, such as OPS-42", guardrail.OneLine(ref))
		}
		t, found := d.Tickets[key]
		if !found {
			return fmt.Errorf("ticket %s not found on the boards you can read", key)
		}
		if req.Type == evidenceTypeDrill && t.Type != evidenceTypeDrill {
			return fmt.Errorf("ticket %s is not a DRILL ticket; cite it with type TICKET", key)
		}
		req.TicketID = &t.ID
	case evidenceTypeBackupRun:
		if !userinput.IsID(ref) {
			return fmt.Errorf("source %q is not the id of a backup run", guardrail.OneLine(ref))
		}
		id := strings.ToLower(ref)
		req.BackupRunID = &id
	}
	return nil
}

// evidenceTicketKey is the ticket key a source names, in upper case, or false when it has not the
// shape of one: a board prefix, a dash and a number.
func evidenceTicketKey(ref string) (string, bool) {
	key := strings.ToUpper(strings.TrimSpace(ref))
	if !ticketKeyPattern.MatchString(key) {
		return "", false
	}
	return key, true
}

// pullRequestRef reads the repository (owner/name) and number of a pull request named by its
// GitHub address or as owner/name#number.
func pullRequestRef(ref string) (string, int, bool) {
	m := pullRequestURLPattern.FindStringSubmatch(ref)
	if m == nil {
		m = pullRequestRefPattern.FindStringSubmatch(ref)
	}
	if m == nil {
		return "", 0, false
	}
	n, err := strconv.Atoi(m[2])
	if err != nil {
		return "", 0, false
	}
	return m[1], n, true
}

// findPullRequestShare picks the PR channel's share of the pull request ref names: by its GitHub
// address, by owner/name#number, or by the share's id. The repository is compared with case
// ignored. A pull request shared twice is refused with both share ids rather than guessed.
func findPullRequestShare(shares []client.PullRequestShare, ref string) (client.PullRequestShare, error) {
	if userinput.IsID(ref) {
		for _, s := range shares {
			if strings.EqualFold(s.ID, ref) {
				return s, nil
			}
		}
		return client.PullRequestShare{}, fmt.Errorf("pull request share %s not found in the PR channel", ref)
	}
	repo, number, ok := pullRequestRef(ref)
	if !ok {
		return client.PullRequestShare{}, fmt.Errorf("source %q is not a pull request: use its GitHub address, "+
			"such as https://github.com/acme/infrastructure/pull/207, or acme/infrastructure#207", guardrail.OneLine(ref))
	}
	var matches []client.PullRequestShare
	for _, s := range shares {
		if strings.EqualFold(s.RepositoryFullName, repo) && s.Number == number {
			matches = append(matches, s)
		}
	}
	switch len(matches) {
	case 1:
		return matches[0], nil
	case 0:
		return client.PullRequestShare{}, fmt.Errorf("pull request %s#%d is not shared in the PR channel; "+
			"share it first (oba kazan pr create)", guardrail.OneLine(repo), number)
	default:
		ids := make([]string, len(matches))
		for i, s := range matches {
			ids[i] = s.ID
		}
		return client.PullRequestShare{}, fmt.Errorf("pull request %s#%d is shared %d times (%s); "+
			"name one share by its id in source_ref", guardrail.OneLine(repo), number, len(matches), strings.Join(ids, ", "))
	}
}

// evidenceRequest is the request that would write e as it is stored.
func evidenceRequest(e client.ComplianceEvidence) client.ComplianceEvidenceRequest {
	return client.ComplianceEvidenceRequest{
		Title: e.Title, Description: e.Description, Type: e.Type, PullRequestID: e.PullRequestID,
		TicketID: e.TicketID, BackupRunID: e.BackupRunID, CollectedAt: deref(e.CollectedAt), ValidUntil: e.ValidUntil,
	}
}

func evidenceChanges(have, want client.ComplianceEvidenceRequest) []string {
	changed := []string{}
	diff := func(name, a, b string) {
		if strings.TrimSpace(a) != strings.TrimSpace(b) {
			changed = append(changed, name)
		}
	}
	diffID := func(name string, a, b *string) {
		if !strings.EqualFold(deref(a), deref(b)) {
			changed = append(changed, name)
		}
	}
	diff("title", have.Title, want.Title)
	diff("description", deref(have.Description), deref(want.Description))
	diff("type", have.Type, want.Type)
	diffID("pullRequestId", have.PullRequestID, want.PullRequestID)
	diffID("ticketId", have.TicketID, want.TicketID)
	diffID("backupRunId", have.BackupRunID, want.BackupRunID)
	diff("collectedAt", have.CollectedAt, want.CollectedAt)
	diff("validUntil", deref(have.ValidUntil), deref(want.ValidUntil))
	return changed
}

// evidenceControlChanges compares the wanted controls (ids with their keys, in the file's order)
// with the current links and returns the keys added and removed.
func evidenceControlChanges(current []client.ComplianceItemControl, wantedIDs, wantedKeys []string) ([]string, []string) {
	have := map[string]bool{}
	for _, ct := range current {
		have[ct.ID] = true
	}
	want := setOf(wantedIDs)
	added, removed := []string{}, []string{}
	for i, id := range wantedIDs {
		if !have[id] {
			added = append(added, wantedKeys[i])
		}
	}
	for _, ct := range current {
		if !want[ct.ID] {
			removed = append(removed, ct.Key)
		}
	}
	return added, removed
}

// LoadEvidenceImport reads, out of --json, the evidence items and the controls once each, every
// page of the PR channel's shares when a row is a pull request, and every ticket a row names
// through the exact key filter, and validates rows against them.
func LoadEvidenceImport(c *client.Client, rows []EvidenceRow) (EvidenceImportPlan, error) {
	lookup := c.Unrecorded()
	existing, err := lookup.ListComplianceEvidence(client.ComplianceListQuery{})
	if err != nil {
		return EvidenceImportPlan{}, err
	}
	controls, err := lookup.ListComplianceControls(client.ComplianceControlQuery{})
	if err != nil {
		return EvidenceImportPlan{}, err
	}
	d := EvidenceImportData{Evidence: existing, Controls: controls, Tickets: map[string]client.Ticket{}}
	needShares := false
	for _, row := range rows {
		typ, err := parseEnum("type", row.Type, EvidenceTypes)
		if err != nil {
			continue // ValidateEvidenceImport reports the type.
		}
		switch typ {
		case evidenceTypePullRequest:
			needShares = true
		case evidenceTypeTicket, evidenceTypeDrill:
			key, ok := evidenceTicketKey(row.Source)
			if _, done := d.Tickets[key]; !ok || done {
				continue
			}
			t, err := lookup.FindTicketByKey(key)
			var apiErr *client.APIError
			if errors.As(err, &apiErr) && apiErr.Status == http.StatusNotFound {
				continue
			}
			if err != nil {
				return EvidenceImportPlan{}, err
			}
			d.Tickets[key] = t
		}
	}
	if needShares {
		if d.PullRequests, err = allPullRequestShares(lookup); err != nil {
			return EvidenceImportPlan{}, err
		}
	}
	return ValidateEvidenceImport(rows, d)
}

// allPullRequestShares reads every page of the PR channel's shares; the API has no filter by
// repository or number.
func allPullRequestShares(c *client.Client) ([]client.PullRequestShare, error) {
	var shares []client.PullRequestShare
	for page := 1; ; page++ {
		q := url.Values{}
		q.Set("page", strconv.Itoa(page))
		q.Set("amount", strconv.Itoa(pullRequestSharePageSize))
		p, err := c.ListPullRequestShares(q)
		if err != nil {
			return nil, err
		}
		shares = append(shares, p.Shares...)
		if len(p.Shares) == 0 || page >= p.TotalPages {
			return shares, nil
		}
	}
}

// ApplyEvidenceImport creates the missing items in ascending number of the Kalkan keys and updates
// the changed ones, and returns how many items were written. An item whose fields or controls change
// is sent as one update with the version of its detail, read out of --json just before (a created
// item takes the detail the create answered, and its controls are set through that update). FILE
// items are created without files. An item changed between that read and the update is refused
// with the stale-version message.
func ApplyEvidenceImport(c *client.Client, plan EvidenceImportPlan) (int, error) {
	lookup := c.Unrecorded()
	applied := 0
	for i := range plan.Items {
		it := &plan.Items[i]
		if it.Action == ActionUnchanged {
			continue
		}
		var detail client.ComplianceEvidence
		if it.Action == ActionCreate {
			created, err := c.CreateComplianceEvidence(it.request)
			if err != nil {
				return applied, fmt.Errorf("evidence of line %d (%s): %w", it.Line, guardrail.OneLine(it.KalkanKey), err)
			}
			it.ID = created.ID
			it.Key = created.Key
			it.setControls = len(it.controlIDs) > 0
			if !it.setControls {
				applied++
				continue
			}
			detail = created
		} else {
			read, err := lookup.GetComplianceEvidence(it.ID)
			if err != nil {
				return applied, fmt.Errorf("evidence %s: %w", it.Key, err)
			}
			detail = read
		}
		req := client.ComplianceEvidenceUpdateRequest{
			ComplianceEvidenceRequest: evidenceRequest(detail),
			ControlIDs:                detail.ControlIDs,
			Version:                   detail.Version,
		}
		if it.Action == ActionUpdate && it.fieldsChanged {
			req.ComplianceEvidenceRequest = it.request
		}
		if it.setControls {
			req.ControlIDs = it.controlIDs
		}
		if _, err := c.UpdateComplianceEvidence(it.ID, req); err != nil {
			return applied, fmt.Errorf("evidence %s: %w", it.Key, explainStale(err, it.Key))
		}
		applied++
	}
	return applied, nil
}

// PrintEvidenceImportPlan writes the plan per item with its control changes and, for a FILE item
// it creates, the files to attach afterwards, then the totals and how to attach those files.
func PrintEvidenceImportPlan(out io.Writer, plan EvidenceImportPlan) {
	files := 0
	PrintImportPlan(out, "evidence item", plan.importItems(), func(i int) []string {
		it := plan.Items[i]
		var lines []string
		if len(it.ControlsAdded) > 0 {
			lines = append(lines, "add controls: "+guardrail.OneLine(strings.Join(it.ControlsAdded, ", ")))
		}
		if len(it.ControlsRemoved) > 0 {
			lines = append(lines, "remove controls: "+guardrail.OneLine(strings.Join(it.ControlsRemoved, ", ")))
		}
		if it.FilesToAttach {
			files++
			line := "created without files"
			if it.Source != "" {
				line += "; attach afterwards: " + guardrail.OneLine(it.Source)
			}
			lines = append(lines, line)
		}
		return lines
	})
	if files > 0 {
		_, _ = fmt.Fprintf(out, "%d FILE item(s) are created without files: attach them afterwards with %s.\n",
			files, evidenceFileAddHint)
	}
}

// PrintCreatedEvidenceKeys writes the Kalkan key and the Kazan key of every item a run created,
// then the keys of the FILE items whose files are still to attach.
func PrintCreatedEvidenceKeys(out io.Writer, plan EvidenceImportPlan) {
	PrintCreatedKeys(out, plan.importItems())
	var keys []string
	for _, it := range plan.Items {
		if it.FilesToAttach && it.Key != "" {
			keys = append(keys, guardrail.OneLine(it.Key))
		}
	}
	if len(keys) > 0 {
		_, _ = fmt.Fprintf(out, "Attach the files of %s with %s.\n", strings.Join(keys, ", "), evidenceFileAddHint)
	}
}
