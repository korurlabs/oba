package compliance

import (
	"fmt"
	"regexp"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// clausePattern is the shape of an ISO clause id, such as 6.1.3 or 9.2: the catalogue holds Annex A
// only, so these rows are skipped with a warning rather than refused.
var clausePattern = regexp.MustCompile(`^[0-9]+(\.[0-9]+)*$`)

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
			bad("%s %s is already on line %d", key, guardrail.OneLine(row.ISOID), first)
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
