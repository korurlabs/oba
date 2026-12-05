package compliance

import (
	"errors"
	"fmt"
	"io"
	"net/http"
	"regexp"
	"sort"
	"strconv"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// DefaultRiskKeyPrefix is the prefix of risk keys when the settings do not name one.
const DefaultRiskKeyPrefix = "RSK"

// sourceIDPattern is the id of a risk in the file: Kalkan's R-07 or a key such as RSK-07. Only its
// number is kept; the key is the organization's risk prefix with that number.
var sourceIDPattern = regexp.MustCompile(`^[A-Z][A-Z0-9]{0,9}-([0-9]+)$`)

var riskColumns = []csvColumn{
	{Name: "kalkan_id", Aliases: []string{"key", "risk_key"}, Required: true},
	{Name: "title", Required: true},
	{Name: "category"},
	{Name: "owner_role", Aliases: []string{"owner"}, Required: true},
	{Name: "likelihood", Required: true},
	{Name: "impact", Required: true},
	{Name: "score"},
	{Name: "treatment", Required: true},
	{Name: "status", Required: true},
	{Name: "residual_level", Aliases: []string{"residual"}},
	{Name: "approval", Required: true},
	{Name: "approved_on"},
	{Name: "approved_by"},
	{Name: "acceptance_justification"},
	{Name: "assets", Aliases: []string{"asset_refs", "asset_keys"}, Required: true},
	{Name: "requirements", Aliases: []string{"requirement_codes", "annex_a"}},
	{Name: "vulnerabilities", Aliases: []string{"vulnerability_keys"}},
	{Name: "description"},
	{Name: "treatment_plan"},
}

// RiskRow is one line of a risk import file. SourceID is the id in the file, such as R-07; Score
// is for checking only, never sent. HasVulnerabilities is false when the file has no
// vulnerabilities column, so that the import leaves the risks' vulnerabilities alone.
type RiskRow struct {
	Line               int
	SourceID           string
	Input              RiskInput
	Likelihood, Impact string
	Score              string
	Requirements       []string
	Vulnerabilities    []string
	HasVulnerabilities bool
	HasRequirements    bool
}

// ParseRiskFile reads a risk import file (RFC 4180, Markdown fields quoted and newlines allowed)
// with the columns of PHASE3_RISK_SPEC section 8.1, assets in place of asset_refs: kalkan_id,
// title, category, owner_role, likelihood, impact, score, treatment, status, residual_level,
// approval, approved_on, approved_by, acceptance_justification, assets, requirements, optionally
// vulnerabilities, description and treatment_plan. Lists are ;-separated. It checks the layout
// only; ValidateRiskImport checks the values.
func ParseRiskFile(r io.Reader) ([]RiskRow, error) {
	records, err := readCSV(r, "risk", riskColumns)
	if err != nil {
		return nil, err
	}
	rows := make([]RiskRow, 0, len(records))
	for _, rec := range records {
		_, hasVulns := rec.Values["vulnerabilities"]
		_, hasReqs := rec.Values["requirements"]
		rows = append(rows, RiskRow{
			Line:     rec.Line,
			SourceID: strings.ToUpper(rec.get("kalkan_id")),
			Input: RiskInput{
				Title: rec.get("title"), Category: rec.get("category"), Description: rec.get("description"),
				OwnerRole: rec.get("owner_role"), Treatment: rec.get("treatment"),
				TreatmentPlan: rec.get("treatment_plan"), ResidualLevel: rec.get("residual_level"),
				Status: rec.get("status"), Approval: rec.get("approval"), ApprovedOn: rec.get("approved_on"),
				ApprovedBy: rec.get("approved_by"), AcceptanceJustification: rec.get("acceptance_justification"),
				Assets: upper(splitList(rec.get("assets"))),
			},
			Likelihood:         rec.get("likelihood"),
			Impact:             rec.get("impact"),
			Score:              rec.get("score"),
			Requirements:       splitList(rec.get("requirements")),
			Vulnerabilities:    upper(splitList(rec.get("vulnerabilities"))),
			HasVulnerabilities: hasVulns,
			HasRequirements:    hasReqs,
		})
	}
	return rows, nil
}

// RiskImportItem is what the import does to one risk, with its link changes.
type RiskImportItem struct {
	ImportItem
	SourceID               string   `json:"sourceId"`
	RequirementsAdded      []string `json:"requirementsAdded"`
	RequirementsRemoved    []string `json:"requirementsRemoved"`
	VulnerabilitiesAdded   []string `json:"vulnerabilitiesAdded"`
	VulnerabilitiesRemoved []string `json:"vulnerabilitiesRemoved"`
	request                client.ComplianceRiskRequest
	fieldsChanged          bool
	requirementIDs         []string
	setRequirements        bool
	vulnerabilityIDs       []string
	setVulnerabilities     bool
}

// RiskImportPlan is the import of one risk file, in ascending key number.
type RiskImportPlan struct {
	FrameworkKey string           `json:"frameworkKey"`
	Items        []RiskImportItem `json:"items"`
}

func (p RiskImportPlan) importItems() []ImportItem {
	out := make([]ImportItem, len(p.Items))
	for i, it := range p.Items {
		out[i] = it.ImportItem
	}
	return out
}

// Counts sums the plan per action.
func (p RiskImportPlan) Counts() ImportCounts { return countItems(p.importItems()) }

// Writes is the number of risks the plan writes.
func (p RiskImportPlan) Writes() int {
	n := p.Counts()
	return n.Create + n.Update
}

// RiskImportReport is the --json result of risk import.
type RiskImportReport struct {
	FrameworkKey string           `json:"frameworkKey"`
	DryRun       bool             `json:"dryRun"`
	Applied      int              `json:"applied"`
	Counts       ImportCounts     `json:"counts"`
	Items        []RiskImportItem `json:"items"`
}

// Report is the --json result of the plan; applied is the number of risks written.
func (p RiskImportPlan) Report(dryRun bool, applied int) RiskImportReport {
	return RiskImportReport{FrameworkKey: p.FrameworkKey, DryRun: dryRun, Applied: applied, Counts: p.Counts(), Items: p.Items}
}

// RiskImportData is what a risk file is checked against: the organization's risk prefix, risks and
// assets, the requirements of the framework, and the vulnerabilities the file names, found by
// exact key (a key absent from the map was not found).
type RiskImportData struct {
	Prefix          string
	FrameworkKey    string
	Risks           []client.ComplianceRisk
	Assets          []client.ComplianceAsset
	Requirements    []client.ComplianceRequirement
	Vulnerabilities map[string]client.Vulnerability
}

// ValidateRiskImport checks every row and returns the plan. A row with a malformed or repeated id,
// an invalid value, a score that is not likelihood × impact, no asset, an asset key no asset has,
// a code that is no requirement of the framework or a vulnerability key no vulnerability has
// refuses the whole file with every problem listed. Each risk the file names gets exactly the
// fields, assets and requirements of its row, and its vulnerabilities when the file has that
// column.
func ValidateRiskImport(rows []RiskRow, d RiskImportData) (RiskImportPlan, error) {
	prefix := d.Prefix
	if prefix == "" {
		prefix = DefaultRiskKeyPrefix
	}
	plan := RiskImportPlan{FrameworkKey: d.FrameworkKey, Items: []RiskImportItem{}}
	riskByKey := map[string]client.ComplianceRisk{}
	maxNumber := 0
	for _, r := range d.Risks {
		riskByKey[strings.ToUpper(r.Key)] = r
		maxNumber = max(maxNumber, r.Number)
	}
	assetByKey := map[string]client.ComplianceAsset{}
	for _, a := range d.Assets {
		assetByKey[strings.ToUpper(a.Key)] = a
	}
	requirementByCode := map[string]client.ComplianceRequirement{}
	for _, r := range d.Requirements {
		requirementByCode[strings.ToUpper(r.Code)] = r
	}
	var problems []string
	seen := map[int]int{}
	for _, row := range rows {
		var rowProblems []string
		bad := func(format string, args ...any) {
			rowProblems = append(rowProblems, fmt.Sprintf(format, args...))
		}
		m := sourceIDPattern.FindStringSubmatch(row.SourceID)
		if m == nil {
			problems = append(problems, fmt.Sprintf("line %d: %q is not a risk id, such as R-07 or RSK-07",
				row.Line, guardrail.OneLine(row.SourceID)))
			continue
		}
		number, _ := strconv.Atoi(m[1])
		key := fmt.Sprintf("%s-%s", prefix, keyNumber(m[1]))
		if first, dup := seen[number]; dup {
			problems = append(problems, fmt.Sprintf("line %d: %s is already on line %d", row.Line, row.SourceID, first))
			continue
		}
		seen[number] = row.Line
		in := row.Input
		var err error
		if in.Likelihood, err = ParseLevelValue("likelihood", row.Likelihood); err != nil {
			bad("%s", err)
		}
		if in.Impact, err = ParseLevelValue("impact", row.Impact); err != nil {
			bad("%s", err)
		}
		req, err := in.Request()
		if err != nil {
			bad("%s", err)
		}
		if row.Score != "" {
			if score, err := strconv.Atoi(row.Score); err != nil || score != in.Likelihood*in.Impact {
				bad("score %s is not likelihood %d × impact %d", guardrail.OneLine(row.Score), in.Likelihood, in.Impact)
			}
		}
		req.AssetIDs = []string{}
		for _, k := range in.Assets {
			if a, ok := assetByKey[k]; ok {
				req.AssetIDs = append(req.AssetIDs, a.ID)
			} else if storedKeyPattern.MatchString(k) {
				bad("asset %s not found in this organization", k)
			}
		}
		var requirementIDs []string
		for _, code := range row.Requirements {
			if r, ok := requirementByCode[strings.ToUpper(code)]; ok {
				requirementIDs = append(requirementIDs, r.ID)
			} else {
				bad("%q is not a requirement of %s", guardrail.OneLine(code), d.FrameworkKey)
			}
		}
		var vulnerabilityIDs []string
		for _, k := range row.Vulnerabilities {
			if v, ok := d.Vulnerabilities[k]; ok {
				vulnerabilityIDs = append(vulnerabilityIDs, v.ID)
			} else {
				bad("vulnerability %s not found in this organization", guardrail.OneLine(k))
			}
		}
		if len(rowProblems) > 0 {
			problems = append(problems, fmt.Sprintf("line %d: %s: %s", row.Line, row.SourceID, strings.Join(rowProblems, "; ")))
			continue
		}
		it := RiskImportItem{
			ImportItem: ImportItem{Line: row.Line, Key: key, Name: req.Title, Changed: []string{}, number: number},
			SourceID:   row.SourceID, RequirementsAdded: []string{}, RequirementsRemoved: []string{},
			VulnerabilitiesAdded: []string{}, VulnerabilitiesRemoved: []string{}, request: req,
		}
		current, exists := riskByKey[key]
		var currentRequirements, currentVulnerabilities []string
		if exists {
			it.ID = current.ID
			currentReq, _ := riskInput(current).Request()
			for _, a := range current.Assets {
				currentReq.AssetIDs = append(currentReq.AssetIDs, a.ID)
			}
			it.Changed = riskChanges(currentReq, req)
			it.fieldsChanged = len(it.Changed) > 0
			for _, r := range current.Requirements {
				currentRequirements = append(currentRequirements, r.ID)
			}
			for _, v := range current.Vulnerabilities {
				currentVulnerabilities = append(currentVulnerabilities, v.ID)
			}
		}
		if row.HasRequirements {
			it.requirementIDs, it.RequirementsAdded, it.RequirementsRemoved =
				requirementChanges(d.Requirements, currentRequirements, requirementIDs)
			it.setRequirements = len(it.RequirementsAdded) > 0 || len(it.RequirementsRemoved) > 0
		}
		if row.HasVulnerabilities {
			it.vulnerabilityIDs = vulnerabilityIDs
			it.VulnerabilitiesAdded, it.VulnerabilitiesRemoved =
				vulnerabilityChanges(current.Vulnerabilities, row.Vulnerabilities, d.Vulnerabilities)
			it.setVulnerabilities = len(it.VulnerabilitiesAdded) > 0 || len(it.VulnerabilitiesRemoved) > 0
		}
		switch {
		case !exists:
			it.Action = ActionCreate
		case it.fieldsChanged || it.setRequirements || it.setVulnerabilities:
			it.Action = ActionUpdate
			if it.setRequirements {
				it.Changed = append(it.Changed, "requirements")
			}
			if it.setVulnerabilities {
				it.Changed = append(it.Changed, "vulnerabilities")
			}
		default:
			it.Action = ActionUnchanged
		}
		plan.Items = append(plan.Items, it)
	}
	if len(problems) > 0 {
		return RiskImportPlan{}, &ImportError{What: "risk", Problems: problems}
	}
	sort.SliceStable(plan.Items, func(i, j int) bool { return plan.Items[i].number < plan.Items[j].number })
	if err := checkCreateOrder("risk", plan.importItems(), maxNumber); err != nil {
		return RiskImportPlan{}, err
	}
	return plan, nil
}

// requirementChanges compares the wanted requirement ids of the framework with the current links
// and returns the ids to send, in the catalogue's order, and the codes added and removed. Links to
// other frameworks are not touched.
func requirementChanges(catalogue []client.ComplianceRequirement, current, wanted []string) ([]string, []string, []string) {
	have, want := setOf(current), setOf(wanted)
	ids, added, removed := []string{}, []string{}, []string{}
	for _, r := range catalogue {
		switch {
		case want[r.ID] && !have[r.ID]:
			added = append(added, r.Code)
		case have[r.ID] && !want[r.ID]:
			removed = append(removed, r.Code)
		}
		if want[r.ID] {
			ids = append(ids, r.ID)
		}
	}
	return ids, added, removed
}

func vulnerabilityChanges(current []client.ComplianceRiskVulnerability, wanted []string,
	found map[string]client.Vulnerability) ([]string, []string) {
	have := map[string]bool{}
	for _, v := range current {
		have[v.ID] = true
	}
	want := map[string]bool{}
	added, removed := []string{}, []string{}
	for _, k := range wanted {
		v := found[k]
		if want[v.ID] {
			continue
		}
		want[v.ID] = true
		if !have[v.ID] {
			added = append(added, v.Key)
		}
	}
	for _, v := range current {
		if !want[v.ID] {
			removed = append(removed, v.Key)
		}
	}
	return added, removed
}

func riskChanges(have, want client.ComplianceRiskRequest) []string {
	changed := []string{}
	diff := func(name, a, b string) {
		if strings.TrimSpace(a) != strings.TrimSpace(b) {
			changed = append(changed, name)
		}
	}
	diff("title", have.Title, want.Title)
	diff("category", deref(have.Category), deref(want.Category))
	diff("description", deref(have.Description), deref(want.Description))
	diff("ownerRole", have.OwnerRole, want.OwnerRole)
	diff("likelihood", strconv.Itoa(have.Likelihood), strconv.Itoa(want.Likelihood))
	diff("impact", strconv.Itoa(have.Impact), strconv.Itoa(want.Impact))
	diff("treatment", have.Treatment, want.Treatment)
	diff("treatmentPlan", deref(have.TreatmentPlan), deref(want.TreatmentPlan))
	diff("residualLevel", deref(have.ResidualLevel), deref(want.ResidualLevel))
	diff("status", have.Status, want.Status)
	diff("approval", have.Approval, want.Approval)
	diff("approvedOn", deref(have.ApprovedOn), deref(want.ApprovedOn))
	diff("approvedBy", deref(have.ApprovedBy), deref(want.ApprovedBy))
	diff("acceptanceJustification", deref(have.AcceptanceJustification), deref(want.AcceptanceJustification))
	a, b := setOf(have.AssetIDs), setOf(want.AssetIDs)
	same := len(a) == len(b)
	for id := range b {
		if !a[id] {
			same = false
		}
	}
	if !same {
		changed = append(changed, "assets")
	}
	return changed
}

// LoadRiskImport reads, out of --json, the settings, the risks, the assets and the requirements of
// the framework once each, and every vulnerability the file names through the exact key filter,
// and validates rows against them. A framework with no requirements is refused as not found.
func LoadRiskImport(c *client.Client, rows []RiskRow, frameworkKey string) (RiskImportPlan, error) {
	frameworkKey = strings.TrimSpace(frameworkKey)
	if frameworkKey == "" {
		return RiskImportPlan{}, errors.New("--framework cannot be empty")
	}
	lookup := c.Unrecorded()
	settings, err := lookup.GetComplianceSettings()
	if err != nil {
		return RiskImportPlan{}, err
	}
	existing, err := lookup.ListComplianceRisks(client.ComplianceListQuery{})
	if err != nil {
		return RiskImportPlan{}, err
	}
	allAssets, err := lookup.ListComplianceAssets(client.ComplianceListQuery{})
	if err != nil {
		return RiskImportPlan{}, err
	}
	requirements, err := lookup.ListComplianceRequirements(client.ComplianceRequirementQuery{FrameworkKey: frameworkKey})
	if err != nil {
		return RiskImportPlan{}, err
	}
	if len(requirements) == 0 {
		return RiskImportPlan{}, &client.APIError{Status: http.StatusNotFound, Code: client.CodeComplianceFrameworkNotFound,
			Message: fmt.Sprintf("framework %s not found", frameworkKey)}
	}
	vulns := map[string]client.Vulnerability{}
	for _, row := range rows {
		for _, k := range row.Vulnerabilities {
			if _, done := vulns[k]; done || !storedKeyPattern.MatchString(k) {
				continue
			}
			v, err := ResolveVulnerability(c, k)
			var apiErr *client.APIError
			if errors.As(err, &apiErr) && apiErr.Status == http.StatusNotFound {
				continue
			}
			if err != nil {
				return RiskImportPlan{}, err
			}
			vulns[k] = v
		}
	}
	return ValidateRiskImport(rows, RiskImportData{
		Prefix: settings.RiskKeyPrefix, FrameworkKey: frameworkKey, Risks: existing, Assets: allAssets,
		Requirements: requirements, Vulnerabilities: vulns,
	})
}

// ApplyRiskImport creates the missing risks in ascending number and updates the changed ones, then
// replaces the requirement and vulnerability links that differ, and returns how many risks were
// written. A created risk whose key is not the expected one stops the import.
func ApplyRiskImport(c *client.Client, plan RiskImportPlan) (int, error) {
	applied := 0
	for i := range plan.Items {
		it := &plan.Items[i]
		if it.Action == ActionUnchanged {
			continue
		}
		if it.Action == ActionCreate {
			created, err := c.CreateComplianceRisk(it.request)
			if err != nil {
				return applied, fmt.Errorf("risk %s: %w", it.Key, err)
			}
			it.ID = created.ID
			if !strings.EqualFold(created.Key, it.Key) {
				return applied + 1, fmt.Errorf("risk %s was created as %s, so the import stopped; fix or delete %s and run it again",
					it.Key, guardrail.OneLine(created.Key), guardrail.OneLine(created.Key))
			}
			it.setRequirements = len(it.requirementIDs) > 0
			it.setVulnerabilities = len(it.vulnerabilityIDs) > 0
		} else if it.fieldsChanged {
			if _, err := c.UpdateComplianceRisk(it.ID, it.request); err != nil {
				return applied, fmt.Errorf("risk %s: %w", it.Key, err)
			}
		}
		if it.setRequirements {
			if _, err := c.SetComplianceRiskRequirements(it.ID, client.ComplianceControlRequirementsRequest{
				FrameworkKey: plan.FrameworkKey, RequirementIDs: it.requirementIDs}); err != nil {
				return applied, fmt.Errorf("requirements of risk %s: %w", it.Key, err)
			}
		}
		if it.setVulnerabilities {
			if _, err := c.SetComplianceRiskVulnerabilities(it.ID, client.ComplianceRiskVulnerabilitiesRequest{
				VulnerabilityIDs: it.vulnerabilityIDs}); err != nil {
				return applied, fmt.Errorf("vulnerabilities of risk %s: %w", it.Key, err)
			}
		}
		applied++
	}
	return applied, nil
}

// PrintRiskImportPlan writes the plan per risk with its link changes, and the totals.
func PrintRiskImportPlan(out io.Writer, plan RiskImportPlan) {
	byKey := map[string]RiskImportItem{}
	for _, it := range plan.Items {
		byKey[it.Key] = it
	}
	PrintImportPlan(out, "risk", plan.importItems(), func(item ImportItem) []string {
		it := byKey[item.Key]
		var lines []string
		for _, p := range []struct {
			label string
			codes []string
		}{
			{"add requirements:", it.RequirementsAdded}, {"remove requirements:", it.RequirementsRemoved},
			{"add vulnerabilities:", it.VulnerabilitiesAdded}, {"remove vulnerabilities:", it.VulnerabilitiesRemoved},
		} {
			if len(p.codes) > 0 {
				lines = append(lines, p.label+" "+guardrail.OneLine(strings.Join(p.codes, ", ")))
			}
		}
		return lines
	})
}
