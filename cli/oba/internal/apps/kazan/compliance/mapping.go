package compliance

import (
	"encoding/csv"
	"errors"
	"fmt"
	"io"
	"net/http"
	"reflect"
	"regexp"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// DefaultFrameworkKey is the framework a mapping file is imported into unless --framework names
// another.
const DefaultFrameworkKey = "ISO27001:2022"

// The columns of a mapping file. confidence is the reviewer's note on a link and may be missing;
// it is read but not sent.
const (
	columnControlKey = "control_key"
	columnISOID      = "iso_id"
	columnConfidence = "confidence"
)

// clausePattern is the shape of an ISO clause id, such as 6.1.3 or 9.2: the catalogue holds Annex A
// only, so these rows are skipped with a warning rather than refused.
var clausePattern = regexp.MustCompile(`^[0-9]+(\.[0-9]+)*$`)

// MappingRow is one line of a mapping file. Line counts from 1 with the header as line 1.
type MappingRow struct {
	Line       int
	ControlKey string
	ISOID      string
	Confidence string
}

// SkippedRow is a row the import leaves out: a clause id, which the catalogue does not hold yet.
type SkippedRow struct {
	Line       int    `json:"line"`
	ControlKey string `json:"controlKey"`
	ISOID      string `json:"isoId"`
}

// MappingError refuses a whole file: every bad row is listed and nothing is written.
type MappingError struct {
	Problems []string
}

func (e *MappingError) Error() string {
	return fmt.Sprintf("the mapping file has %d problem(s); nothing was changed:\n  %s",
		len(e.Problems), strings.Join(e.Problems, "\n  "))
}

// ParseMapping reads a mapping file: a header with the columns control_key and iso_id, in any
// order, optionally confidence, then one link per line. Values are trimmed; blank lines are
// skipped. It checks the layout only; ValidateMapping checks the values against the organization.
func ParseMapping(r io.Reader) ([]MappingRow, error) {
	reader := csv.NewReader(r)
	reader.FieldsPerRecord = -1
	reader.TrimLeadingSpace = true
	header, err := reader.Read()
	if errors.Is(err, io.EOF) {
		return nil, errors.New("the mapping file is empty: it needs the header control_key,iso_id,confidence")
	}
	if err != nil {
		return nil, fmt.Errorf("failed to read the mapping file: %w", err)
	}
	columns := map[string]int{}
	for i, name := range header {
		name = strings.ToLower(strings.TrimSpace(strings.TrimPrefix(name, "\ufeff")))
		if _, seen := columns[name]; seen {
			return nil, fmt.Errorf("the header names column %s twice", name)
		}
		columns[name] = i
	}
	for _, name := range []string{columnControlKey, columnISOID} {
		if _, ok := columns[name]; !ok {
			return nil, fmt.Errorf("the header has no column %s: it must be control_key,iso_id,confidence", name)
		}
	}
	field := func(record []string, name string) string {
		i, ok := columns[name]
		if !ok || i >= len(record) {
			return ""
		}
		return strings.TrimSpace(record[i])
	}
	var rows []MappingRow
	for {
		record, err := reader.Read()
		if errors.Is(err, io.EOF) {
			return rows, nil
		}
		if err != nil {
			return nil, fmt.Errorf("failed to read the mapping file: %w", err)
		}
		line, _ := reader.FieldPos(0)
		rows = append(rows, MappingRow{
			Line:       line,
			ControlKey: field(record, columnControlKey),
			ISOID:      field(record, columnISOID),
			Confidence: field(record, columnConfidence),
		})
	}
}

// ControlPlan is what the import does to one control: the codes it adds, removes and keeps.
// Unnamed is true for a control the file does not name, whose links in the framework all go.
// WantedIDs are the ids of the framework's requirements the file links the control to, in the API's
// order; the links of other frameworks are added from the control's detail when the plan is applied.
type ControlPlan struct {
	ControlID   string   `json:"controlId"`
	ControlKey  string   `json:"controlKey"`
	ControlName string   `json:"controlName"`
	Added       []string `json:"added"`
	Removed     []string `json:"removed"`
	Unchanged   []string `json:"unchanged"`
	Unnamed     bool     `json:"unnamed"`
	WantedIDs   []string `json:"-"`
}

// updateRequest is the control update that gives control ct its planned links: its fields and
// version as its detail has them, a nil outcome and status so the API keeps both, and the full set of
// ids over every framework. The update replaces the whole set while the file maps one framework, so
// every id of ct that is not a requirement of that framework (frameworkIDs) is sent back as it is,
// followed by the framework's ids the file gives.
func (p ControlPlan) updateRequest(ct client.ComplianceControlDetail, frameworkIDs map[string]bool) client.ComplianceControlUpdateRequest {
	ids := []string{}
	for _, id := range ct.RequirementIDs {
		if !frameworkIDs[strings.ToLower(id)] {
			ids = append(ids, id)
		}
	}
	ids = append(ids, p.WantedIDs...)
	return client.ComplianceControlUpdateRequest{Name: ct.Name, Description: ct.Description, Expected: ct.Expected,
		Weight: ct.Weight, Category: ct.Category, RequirementIDs: ids, Version: ct.Version}
}

// Changed reports whether the control's links differ from the file.
func (p ControlPlan) Changed() bool {
	return len(p.Added) > 0 || len(p.Removed) > 0
}

// SkippedControl is a control the file names only on skipped rows: the import leaves its links
// alone rather than clearing them.
type SkippedControl struct {
	ControlID   string `json:"controlId"`
	ControlKey  string `json:"controlKey"`
	ControlName string `json:"controlName"`
}

// MappingPlan is the import of one file: one plan per control the file names, in the order of the
// file, then one per other control linked in the framework, which loses those links; the controls
// left alone and the rows left out. frameworkIDs holds the ids of the framework's requirements, in
// lower case, which tell the framework's links of a control from those of other frameworks.
type MappingPlan struct {
	FrameworkKey    string           `json:"frameworkKey"`
	Controls        []ControlPlan    `json:"controls"`
	SkippedControls []SkippedControl `json:"skippedControls"`
	Skipped         []SkippedRow     `json:"skipped"`
	frameworkIDs    map[string]bool
}

// ValidateMapping checks every row against the organization's controls and the framework's
// requirements, and returns the plan. A row with an unknown or malformed control key, an id that
// is no requirement of the framework, or a link already on an earlier line refuses the whole file
// with every problem listed. A clause id (4 to 10) is skipped and reported. Each control the file
// names on an accepted row gets exactly the links of its accepted rows, so a link it has now and
// the file lacks is removed. The file is the complete mapping of the framework, so a control it does
// not name loses its links in the framework. A control named only on skipped rows is skipped too,
// reported and left alone, since its rows were meant for clauses the catalogue lacks. requirements
// may hold other frameworks too; they are ignored here, and their links are kept when it is applied.
func ValidateMapping(rows []MappingRow, frameworkKey string, controls []client.ComplianceControlListItem,
	requirements []client.ComplianceRequirementListItem) (MappingPlan, error) {
	plan := MappingPlan{FrameworkKey: frameworkKey, Controls: []ControlPlan{}, SkippedControls: []SkippedControl{},
		Skipped: []SkippedRow{}, frameworkIDs: map[string]bool{}}
	controlByKey := map[string]client.ComplianceControlListItem{}
	for _, ch := range controls {
		controlByKey[strings.ToUpper(ch.Key)] = ch
	}
	requirementByCode := map[string]client.ComplianceRequirementListItem{}
	current := map[string]map[string]bool{}
	for _, r := range requirements {
		if !strings.EqualFold(r.FrameworkKey, frameworkKey) {
			continue
		}
		requirementByCode[strings.ToUpper(r.Code)] = r
		plan.frameworkIDs[strings.ToLower(r.ID)] = true
		for _, ct := range r.Controls {
			if current[ct.ID] == nil {
				current[ct.ID] = map[string]bool{}
			}
			current[ct.ID][r.ID] = true
		}
	}

	var problems []string
	seen := map[string]int{}
	wanted := map[string]map[string]bool{}
	var order []client.ComplianceControlListItem
	for _, row := range rows {
		bad := func(format string, args ...any) {
			problems = append(problems, fmt.Sprintf("line %d: ", row.Line)+fmt.Sprintf(format, args...))
		}
		if row.ControlKey == "" || row.ISOID == "" {
			bad("control_key and iso_id are both required")
			continue
		}
		key, ok := controlKey(row.ControlKey)
		if !ok {
			bad("%q is not a control key, such as KCTL-07", guardrail.OneLine(row.ControlKey))
			continue
		}
		ch, known := controlByKey[key]
		if !known {
			bad("control %s not found in this organization", key)
		}
		code := strings.ToUpper(row.ISOID)
		if clausePattern.MatchString(code) {
			plan.Skipped = append(plan.Skipped, SkippedRow{Line: row.Line, ControlKey: key, ISOID: row.ISOID})
			continue
		}
		r, found := requirementByCode[code]
		if !found {
			bad("%q is not a requirement of %s", guardrail.OneLine(row.ISOID), frameworkKey)
		}
		pair := key + "\x00" + code
		if first, dup := seen[pair]; dup {
			bad("%s %s is already on line %d", key, row.ISOID, first)
			continue
		}
		seen[pair] = row.Line
		if !known || !found {
			continue
		}
		if wanted[ch.ID] == nil {
			wanted[ch.ID] = map[string]bool{}
			order = append(order, ch)
		}
		wanted[ch.ID][r.ID] = true
	}
	// A control named only on skipped rows keeps its links: clearing them would undo a mapping the
	// file never meant to change.
	skippedSeen := map[string]bool{}
	for _, s := range plan.Skipped {
		if ch, ok := controlByKey[s.ControlKey]; ok && wanted[ch.ID] == nil && !skippedSeen[ch.ID] {
			skippedSeen[ch.ID] = true
			plan.SkippedControls = append(plan.SkippedControls,
				SkippedControl{ControlID: ch.ID, ControlKey: ch.Key, ControlName: ch.Name})
		}
	}
	if len(problems) > 0 {
		return MappingPlan{}, &MappingError{Problems: problems}
	}
	unnamed := unnamedLinkedControls(requirements, frameworkKey, controls, wanted, skippedSeen)
	named := len(order)
	order = append(order, unnamed...)

	for i, ch := range order {
		p := ControlPlan{ControlID: ch.ID, ControlKey: ch.Key, ControlName: ch.Name, Unnamed: i >= named,
			Added: []string{}, Removed: []string{}, Unchanged: []string{}, WantedIDs: []string{}}
		// The requirements come in the API's order, so the codes and the ids sent keep it.
		for _, r := range requirements {
			if !strings.EqualFold(r.FrameworkKey, frameworkKey) {
				continue
			}
			want, have := wanted[ch.ID][r.ID], current[ch.ID][r.ID]
			switch {
			case want && have:
				p.Unchanged = append(p.Unchanged, r.Code)
			case want:
				p.Added = append(p.Added, r.Code)
			case have:
				p.Removed = append(p.Removed, r.Code)
			}
			if want {
				p.WantedIDs = append(p.WantedIDs, r.ID)
			}
		}
		plan.Controls = append(plan.Controls, p)
	}
	return plan, nil
}

// unnamedLinkedControls returns the controls linked to a requirement of frameworkKey that the file
// neither names nor skips, in the order of the control list; a linked control missing from that list
// follows, named as the requirement row names it, so that no link the file lacks survives.
func unnamedLinkedControls(requirements []client.ComplianceRequirementListItem, frameworkKey string,
	controls []client.ComplianceControlListItem, wanted map[string]map[string]bool, skipped map[string]bool) []client.ComplianceControlListItem {
	linked := map[string]client.ComplianceControlListItem{}
	var linkedOrder []string
	for _, r := range requirements {
		if !strings.EqualFold(r.FrameworkKey, frameworkKey) {
			continue
		}
		for _, ct := range r.Controls {
			if _, seen := linked[ct.ID]; seen || wanted[ct.ID] != nil || skipped[ct.ID] {
				continue
			}
			linked[ct.ID] = client.ComplianceControlListItem{ID: ct.ID, Key: ct.Key, Name: ct.Name}
			linkedOrder = append(linkedOrder, ct.ID)
		}
	}
	var unnamed []client.ComplianceControlListItem
	listed := map[string]bool{}
	for _, ch := range controls {
		if _, ok := linked[ch.ID]; ok && !listed[ch.ID] {
			listed[ch.ID] = true
			unnamed = append(unnamed, ch)
		}
	}
	for _, id := range linkedOrder {
		if !listed[id] {
			unnamed = append(unnamed, linked[id])
		}
	}
	return unnamed
}

// MappingCounts sums a plan.
type MappingCounts struct {
	Controls        int `json:"controls"`
	ChangedControls int `json:"changedControls"`
	Added           int `json:"added"`
	Removed         int `json:"removed"`
	Unchanged       int `json:"unchanged"`
	SkippedControls int `json:"skippedControls"`
	Skipped         int `json:"skipped"`
}

// Counts sums the plan's links per kind of change.
func (p MappingPlan) Counts() MappingCounts {
	n := MappingCounts{Controls: len(p.Controls), SkippedControls: len(p.SkippedControls), Skipped: len(p.Skipped)}
	for _, c := range p.Controls {
		if c.Changed() {
			n.ChangedControls++
		}
		n.Added += len(c.Added)
		n.Removed += len(c.Removed)
		n.Unchanged += len(c.Unchanged)
	}
	return n
}

// MappingReport is the --json result of mapping import.
type MappingReport struct {
	FrameworkKey    string           `json:"frameworkKey"`
	DryRun          bool             `json:"dryRun"`
	Applied         int              `json:"applied"`
	Counts          MappingCounts    `json:"counts"`
	Controls        []ControlPlan    `json:"controls"`
	SkippedControls []SkippedControl `json:"skippedControls"`
	Skipped         []SkippedRow     `json:"skipped"`
}

// Report is the --json result of the plan; applied is the number of controls written.
func (p MappingPlan) Report(dryRun bool, applied int) MappingReport {
	return MappingReport{FrameworkKey: p.FrameworkKey, DryRun: dryRun, Applied: applied, Counts: p.Counts(),
		Controls: p.Controls, SkippedControls: p.SkippedControls, Skipped: p.Skipped}
}

// LoadMapping reads the organization's controls and the requirements of every framework once each,
// out of --json, and validates rows against them. Every framework is read, so that the existence of
// frameworkKey is checked on the same read. A framework with no requirements is refused as not found
// (exit 2).
func LoadMapping(c *client.Client, rows []MappingRow, frameworkKey string) (MappingPlan, error) {
	frameworkKey = strings.TrimSpace(frameworkKey)
	if frameworkKey == "" {
		return MappingPlan{}, errors.New("--framework cannot be empty")
	}
	lookup := c.Unrecorded()
	requirements, err := lookup.ListComplianceRequirements(client.ComplianceRequirementQuery{})
	if err != nil {
		return MappingPlan{}, err
	}
	if !hasFramework(requirements, frameworkKey) {
		return MappingPlan{}, &client.APIError{Status: http.StatusNotFound, Code: client.CodeComplianceFrameworkNotFound,
			Message: fmt.Sprintf("framework %s not found", frameworkKey)}
	}
	controls, err := lookup.ListComplianceControls(client.ComplianceControlQuery{})
	if err != nil {
		return MappingPlan{}, err
	}
	return ValidateMapping(rows, frameworkKey, controls, requirements)
}

// hasFramework reports whether any requirement belongs to frameworkKey, case ignored.
func hasFramework(requirements []client.ComplianceRequirementListItem, frameworkKey string) bool {
	for _, r := range requirements {
		if strings.EqualFold(r.FrameworkKey, frameworkKey) {
			return true
		}
	}
	return false
}

// ApplyMapping sends one control update per changed control and returns how many were written; an
// unchanged control is not sent, so a second run of the same file writes nothing. Before each update
// it reads the control's detail, out of --json, and sends its fields, its version and its links of
// other frameworks back with the framework's links the file gives, so the import changes nothing else.
// A control whose links already equal the new set is not sent. A control changed between that read
// and the update is refused with the stale-version message and the run stops there.
func ApplyMapping(c *client.Client, plan MappingPlan) (int, error) {
	lookup := c.Unrecorded()
	applied := 0
	for _, p := range plan.Controls {
		if !p.Changed() {
			continue
		}
		detail, err := lookup.GetComplianceControl(p.ControlID)
		if err != nil {
			return applied, fmt.Errorf("control %s: %w", guardrail.OneLine(p.ControlKey), err)
		}
		req := p.updateRequest(detail, plan.frameworkIDs)
		if reflect.DeepEqual(idSet(req.RequirementIDs), idSet(detail.RequirementIDs)) {
			continue
		}
		if _, err := c.UpdateComplianceControl(p.ControlID, req); err != nil {
			if err = explainStale(err, p.ControlKey); isStale(err) {
				return applied, err
			}
			return applied, fmt.Errorf("control %s: %w", guardrail.OneLine(p.ControlKey), err)
		}
		applied++
	}
	return applied, nil
}

// PrintMappingPlan writes the skipped rows and controls as warnings to errOut and the plan per
// control to out.
func PrintMappingPlan(out, errOut io.Writer, plan MappingPlan) {
	for _, s := range plan.Skipped {
		_, _ = fmt.Fprintf(errOut, "Warning: line %d: %s %s skipped: clauses 4 to 10 are not in the catalogue yet\n",
			s.Line, s.ControlKey, guardrail.OneLine(s.ISOID))
	}
	for _, s := range plan.SkippedControls {
		_, _ = fmt.Fprintf(errOut, "Warning: %s skipped: all its rows are clause ids, so its links are left alone\n",
			guardrail.OneLine(s.ControlKey))
	}
	for _, p := range plan.Controls {
		state := "unchanged"
		if p.Changed() {
			state = "change"
		}
		if p.Unnamed {
			state += " (not in the file, so its links in the framework are removed)"
		}
		_, _ = fmt.Fprintf(out, "%s %q: %s\n", guardrail.OneLine(p.ControlKey), guardrail.OneLine(p.ControlName), state)
		for _, part := range []struct {
			label string
			codes []string
		}{{"add", p.Added}, {"remove", p.Removed}, {"keep", p.Unchanged}} {
			if len(part.codes) > 0 {
				_, _ = fmt.Fprintf(out, "  %-7s %s\n", part.label+":", strings.Join(part.codes, ", "))
			}
		}
	}
	for _, s := range plan.SkippedControls {
		_, _ = fmt.Fprintf(out, "%s %q: skipped (clause ids only, links left alone)\n",
			guardrail.OneLine(s.ControlKey), guardrail.OneLine(s.ControlName))
	}
	n := plan.Counts()
	_, _ = fmt.Fprintf(out, "%d control(s), %d to change: %d link(s) to add, %d to remove, %d unchanged; "+
		"%d control(s) and %d row(s) skipped.\n",
		n.Controls, n.ChangedControls, n.Added, n.Removed, n.Unchanged, n.SkippedControls, n.Skipped)
}
