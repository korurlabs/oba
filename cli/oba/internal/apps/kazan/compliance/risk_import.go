package compliance

import (
	"errors"
	"fmt"
	"io"
	"net/http"
	"sort"
	"strconv"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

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

// RiskRow is one line of a risk import file. KalkanKey is the risk's key in Kalkan, such as R-07;
// Score is for checking only, never sent. HasVulnerabilities is false when the file has no
// vulnerabilities column, so that the import leaves the risks' vulnerabilities alone.
type RiskRow struct {
	Line               int
	KalkanKey          string
	Input              RiskInput
	Likelihood, Impact string
	Score              string
	Requirements       []string
	Vulnerabilities    []string
	HasVulnerabilities bool
	HasRequirements    bool
}

// ParseRiskFile reads a risk import file (RFC 4180, Markdown fields quoted and newlines allowed)
// with the columns kalkan_id,
// title, category, owner_role, likelihood, impact, score, treatment, status, residual_level,
// approval, approved_on, approved_by, acceptance_justification, assets (or asset_keys),
// requirements (or requirement_codes), optionally vulnerabilities, description and treatment_plan.
// kalkan_id and the assets hold Kalkan keys (R-07, BM-03). Lists are ;-separated. It checks the layout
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
			Line:      rec.Line,
			KalkanKey: strings.ToUpper(rec.get("kalkan_id")),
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

// RiskImportPlan is the import of one risk file, in ascending number of the Kalkan keys.
type RiskImportPlan struct {
	FrameworkKey string           `json:"frameworkKey"`
	Items        []RiskImportItem `json:"items"`
	// frameworkIDs are the requirements of the framework: a risk's links to other frameworks are
	// sent back as they are, since the update replaces the links over every framework.
	frameworkIDs map[string]bool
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

// RiskImportData is what a risk file is checked against: the risks and assets, the requirements
// of the framework, and the vulnerabilities the file names, found by exact key (a key absent from
// the map was not found).
type RiskImportData struct {
	FrameworkKey    string
	Risks           []client.ComplianceRisk
	Assets          []client.ComplianceAsset
	Requirements    []client.ComplianceRequirementListItem
	Vulnerabilities map[string]client.Vulnerability
}

// ValidateRiskImport checks every row and returns the plan. A row with a malformed or repeated
// Kalkan key, an invalid value, a score that is not likelihood × impact, no asset, an asset that is
// not imported, a code that is no requirement of the framework or a vulnerability key no
// vulnerability has refuses the whole file with every problem listed, as does a missing risk whose
// title an existing risk or an earlier new row has (trimmed, case ignored). Kalkan keys are not
// kept: a row is the existing risk whose description notes "Kalkan: <key>", and is otherwise
// created with the next Kazan key and that note. An asset key of a row is mapped through the same
// notes to the asset imported from it (BM-07 links the asset noted "Kalkan: BM-07"); a key no note
// names may still be the Kazan key of an asset. Each risk the file names gets exactly the fields,
// assets and requirements of its row, and its vulnerabilities when the file has that column.
func ValidateRiskImport(rows []RiskRow, d RiskImportData) (RiskImportPlan, error) {
	plan := RiskImportPlan{FrameworkKey: d.FrameworkKey, Items: []RiskImportItem{}}
	imported := newKalkanIndex(d.Risks,
		func(r client.ComplianceRisk) *string { return r.Description },
		func(r client.ComplianceRisk) string { return r.Key })
	titles := newNewNameGuard()
	for _, r := range d.Risks {
		titles.add(r.Title, r.Key)
	}
	assetLinks := newAssetLinkMap(d.Assets)
	requirementByCode := map[string]client.ComplianceRequirementListItem{}
	for _, r := range d.Requirements {
		requirementByCode[strings.ToUpper(r.Code)] = r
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
			problems = append(problems, fmt.Sprintf("line %d: %q is not a Kalkan risk key, such as R-07",
				row.Line, guardrail.OneLine(row.KalkanKey)))
			continue
		}
		if first, dup := seen[row.KalkanKey]; dup {
			problems = append(problems, fmt.Sprintf("line %d: %s is already on line %d", row.Line, row.KalkanKey, first))
			continue
		}
		seen[row.KalkanKey] = row.Line
		in := row.Input
		in.Description = withKalkanNote(in.Description, row.KalkanKey)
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
			if _, ok := kalkanNumber(k); !ok {
				continue // Request has reported the malformed key.
			}
			id, problem := assetLinks.resolve(k)
			if problem != "" {
				bad("%s", problem)
				continue
			}
			req.AssetIDs = append(req.AssetIDs, id)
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
			problems = append(problems, fmt.Sprintf("line %d: %s: %s", row.Line, row.KalkanKey, strings.Join(rowProblems, "; ")))
			continue
		}
		it := RiskImportItem{
			ImportItem: ImportItem{Line: row.Line, KalkanKey: row.KalkanKey, Name: req.Title, Changed: []string{},
				number: number},
			RequirementsAdded: []string{}, RequirementsRemoved: []string{},
			VulnerabilitiesAdded: []string{}, VulnerabilitiesRemoved: []string{}, request: req,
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
		var currentRequirements []string
		if exists {
			it.ID = current.ID
			it.Key = current.Key
			it.Changed = riskChanges(riskRequest(current), req)
			it.fieldsChanged = len(it.Changed) > 0
			for _, r := range current.Requirements {
				currentRequirements = append(currentRequirements, r.ID)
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
	plan.frameworkIDs = map[string]bool{}
	for _, r := range d.Requirements {
		plan.frameworkIDs[r.ID] = true
	}
	return plan, nil
}

// requirementChanges compares the wanted requirement ids of the framework with the current links
// and returns the ids to send, in the catalogue's order, and the codes added and removed. Links to
// other frameworks are not touched.
func requirementChanges(catalogue []client.ComplianceRequirementListItem, current, wanted []string) ([]string, []string, []string) {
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

// LoadRiskImport reads, out of --json, the risks, the assets and the requirements of the framework
// once each, and every vulnerability the file names through the exact key filter,
// and validates rows against them. A framework with no requirements is refused as not found.
func LoadRiskImport(c *client.Client, rows []RiskRow, frameworkKey string) (RiskImportPlan, error) {
	requirements, err := frameworkRequirements(c, frameworkKey)
	if err != nil {
		return RiskImportPlan{}, err
	}
	frameworkKey = strings.TrimSpace(frameworkKey)
	lookup := c.Unrecorded()
	existing, err := lookup.ListComplianceRisks(client.ComplianceListQuery{})
	if err != nil {
		return RiskImportPlan{}, err
	}
	allAssets, err := lookup.ListAllComplianceAssets(client.ComplianceListQuery{})
	if err != nil {
		return RiskImportPlan{}, err
	}
	vulns := map[string]client.Vulnerability{}
	for _, row := range rows {
		for _, k := range row.Vulnerabilities {
			if _, done := vulns[k]; done || !kalkanKeyPattern.MatchString(k) {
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
		FrameworkKey: frameworkKey, Risks: existing, Assets: allAssets,
		Requirements: requirements, Vulnerabilities: vulns,
	})
}

// ApplyRiskImport creates the missing risks in ascending number of the Kalkan keys and updates the
// changed ones, and returns how many risks were written. A risk whose fields or links change is sent
// as one update with the version of its detail, read out of --json just before (a created risk
// takes the detail the create answered): its links to other frameworks go back as they are, and a
// link set the file leaves alone is sent back unchanged. A risk changed between that read and the
// update is refused with the stale-version message.
func ApplyRiskImport(c *client.Client, plan RiskImportPlan) (int, error) {
	lookup := c.Unrecorded()
	applied := 0
	for i := range plan.Items {
		it := &plan.Items[i]
		if it.Action == ActionUnchanged {
			continue
		}
		var detail client.ComplianceRisk
		if it.Action == ActionCreate {
			created, err := c.CreateComplianceRisk(it.request)
			if err != nil {
				return applied, fmt.Errorf("risk of line %d (%s): %w", it.Line, guardrail.OneLine(it.KalkanKey), err)
			}
			it.ID = created.ID
			it.Key = created.Key
			it.setRequirements = len(it.requirementIDs) > 0
			it.setVulnerabilities = len(it.vulnerabilityIDs) > 0
			if !it.setRequirements && !it.setVulnerabilities {
				applied++
				continue
			}
			detail = created
		} else {
			read, err := lookup.GetComplianceRisk(it.ID)
			if err != nil {
				return applied, fmt.Errorf("risk %s: %w", it.Key, err)
			}
			detail = read
		}
		if _, err := c.UpdateComplianceRisk(it.ID, it.updateRequest(detail, plan.frameworkIDs)); err != nil {
			return applied, fmt.Errorf("risk %s: %w", it.Key, explainStale(err, it.Key))
		}
		applied++
	}
	return applied, nil
}

// updateRequest is the update of the risk detail describes: the file's fields when they changed,
// else the stored ones; the framework's requirement links of the file, when they changed, next to
// the links to other frameworks; the file's vulnerabilities when they changed; and the detail's
// version.
func (it RiskImportItem) updateRequest(detail client.ComplianceRisk, frameworkIDs map[string]bool) client.ComplianceRiskUpdateRequest {
	req := client.ComplianceRiskUpdateRequest{
		ComplianceRiskRequest: riskRequest(detail),
		RequirementIDs:        detail.RequirementIDs,
		VulnerabilityIDs:      detail.VulnerabilityIDs,
		Version:               detail.Version,
	}
	if it.Action == ActionCreate || it.fieldsChanged {
		req.ComplianceRiskRequest = it.request
	}
	if it.setRequirements {
		ids := []string{}
		for _, id := range detail.RequirementIDs {
			if !frameworkIDs[id] {
				ids = append(ids, id)
			}
		}
		req.RequirementIDs = append(ids, it.requirementIDs...)
	}
	if it.setVulnerabilities {
		req.VulnerabilityIDs = it.vulnerabilityIDs
	}
	return req
}

// PrintRiskImportPlan writes the plan per risk with its link changes, and the totals.
func PrintRiskImportPlan(out io.Writer, plan RiskImportPlan) {
	PrintImportPlan(out, "risk", plan.importItems(), func(i int) []string {
		it := plan.Items[i]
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

// PrintCreatedRiskKeys writes the Kalkan key and the Kazan key of every risk a run created.
func PrintCreatedRiskKeys(out io.Writer, plan RiskImportPlan) {
	PrintCreatedKeys(out, plan.importItems())
}

// assetLinkMap maps the asset keys of a risk file to assets: a Kalkan key to the asset whose
// description notes it, which is how a risk row naming BM-07 links the asset imported from BM-07,
// and otherwise a Kazan key to the asset that has it.
type assetLinkMap struct {
	imported kalkanIndex[client.ComplianceAsset]
	byKey    map[string]client.ComplianceAsset
}

func newAssetLinkMap(list []client.ComplianceAsset) assetLinkMap {
	m := assetLinkMap{imported: importedAssets(list), byKey: map[string]client.ComplianceAsset{}}
	for _, a := range list {
		m.byKey[strings.ToUpper(a.Key)] = a
	}
	return m
}

// resolve returns the id of the asset key names, or the problem: a Kalkan key noted on several
// assets, or a key that no note names and no asset has.
func (m assetLinkMap) resolve(key string) (string, string) {
	a, found, ambiguous := m.imported.find(key)
	if ambiguous != "" {
		return "", "asset " + ambiguous
	}
	if found {
		return a.ID, ""
	}
	if a, ok := m.byKey[key]; ok {
		return a.ID, ""
	}
	return "", fmt.Sprintf("asset %s is not imported: no asset has the note %q or the key %s; import the assets first",
		key, kalkanNotePrefix+key, key)
}
