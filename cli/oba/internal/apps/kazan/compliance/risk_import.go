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
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
	"github.com/korurlabs/oba-cli/internal/shrine/organization"
)

var riskColumns = []csvColumn{
	{Name: "kalkan_id", Aliases: []string{"key", "risk_key"}, Required: true},
	{Name: "title", Required: true},
	{Name: "category"},
	// Not required here, so that a file with only the old owner_role column gets errOwnerRoleColumn.
	{Name: "owner", Aliases: []string{"owner_email", "owner_id"}},
	// Read only to refuse it: a risk's owner is a user, see errOwnerRoleColumn.
	{Name: "owner_role"},
	{Name: "likelihood", Required: true},
	{Name: "impact", Required: true},
	{Name: "score"},
	{Name: "treatment", Required: true},
	{Name: "status", Required: true},
	{Name: "residual_level", Aliases: []string{"residual"}},
	// Read only to refuse them: only the risk's owner approves it, see errApprovalColumns.
	{Name: "approval"},
	{Name: "approved_on"},
	{Name: "approved_by"},
	{Name: "acceptance_justification"},
	{Name: "assets", Aliases: []string{"asset_refs", "asset_keys"}, Required: true},
	{Name: "controls", Aliases: []string{"control_keys"}},
	// Read only to refuse it: a risk no longer links to requirements, see errRequirementsColumn.
	{Name: "requirements", Aliases: []string{"requirement_codes", "annex_a"}},
	{Name: "vulnerabilities", Aliases: []string{"vulnerability_keys"}},
	{Name: "description"},
	{Name: "treatment_plan"},
}

// errRequirementsColumn refuses a file that still links risks to requirements. A risk links to the
// organization's controls that treat it and its requirements follow from them, so mapping codes to
// controls here would hide that change from whoever wrote the file.
var errRequirementsColumn = errors.New("the risk file has a requirements column, which is no longer read: " +
	"a risk links to the controls that treat it; name them by key in a controls column, such as KCTL-01;KCTL-04")

// errOwnerRoleColumn refuses a file that names a risk's owner by a role. The owner is a user of
// the organization, and guessing a person from a role would assign risks to the wrong people.
var errOwnerRoleColumn = errors.New("the risk file has an owner_role column, which is no longer read: " +
	"a risk's owner is a user; give the owner's e-mail or user id in an owner column")

// approvalColumns are the columns a risk file once used to state an approval.
var approvalColumns = []string{"approval", "approved_on", "approved_by"}

// errApprovalColumns refuses a file that states who approved a risk. ISO/IEC 27001 6.1.3 f) gives
// the approval to the risk's owner, so a typed approval would record one the owner never gave; a
// new risk is a DRAFT until its owner approves it.
var errApprovalColumns = errors.New("the risk file has an approval, approved_on or approved_by column, which is " +
	"no longer read: only the risk's owner approves a risk, with 'oba kazan compliance risk approve'; " +
	"remove those columns")

// errNoOwnerColumn refuses a file without the owner of its risks.
var errNoOwnerColumn = errors.New("the header of the risk file has no column owner: " +
	"give the e-mail or the user id of each risk's owner")

// RiskRow is one line of a risk import file. KalkanKey is the risk's key in Kalkan, such as R-07;
// Score is for checking only, never sent. HasVulnerabilities is false when the file has no
// vulnerabilities column, so that the import leaves the risks' vulnerabilities alone.
type RiskRow struct {
	Line               int
	KalkanKey          string
	Input              RiskInput
	Likelihood, Impact string
	Score              string
	Controls           []string
	Vulnerabilities    []string
	HasVulnerabilities bool
	HasControls        bool
}

// ParseRiskFile reads a risk import file (RFC 4180, Markdown fields quoted and newlines allowed)
// with the columns kalkan_id,
// title, category, owner (or owner_email), likelihood, impact, score, treatment, status, residual_level,
// acceptance_justification, assets (or asset_keys), and
// optionally controls (or control_keys), vulnerabilities, description and treatment_plan.
// kalkan_id and the assets hold Kalkan keys (R-07, BM-03); controls hold Kazan control keys
// (KCTL-01); owner holds the e-mail or the user id of each risk's owner. Lists are ;-separated. A
// requirements, an owner_role, an approval, an approved_on or an approved_by column is refused. It checks the layout only;
// ValidateRiskImport checks the values.
func ParseRiskFile(r io.Reader) ([]RiskRow, error) {
	records, err := readCSV(r, "risk", riskColumns)
	if err != nil {
		return nil, err
	}
	rows := make([]RiskRow, 0, len(records))
	for _, rec := range records {
		_, hasVulns := rec.Values["vulnerabilities"]
		if _, hasReqs := rec.Values["requirements"]; hasReqs {
			return nil, errRequirementsColumn
		}
		if _, hasRole := rec.Values["owner_role"]; hasRole {
			return nil, errOwnerRoleColumn
		}
		for _, column := range approvalColumns {
			if _, has := rec.Values[column]; has {
				return nil, errApprovalColumns
			}
		}
		if _, hasOwner := rec.Values["owner"]; !hasOwner {
			return nil, errNoOwnerColumn
		}
		_, hasControls := rec.Values["controls"]
		rows = append(rows, RiskRow{
			Line:      rec.Line,
			KalkanKey: strings.ToUpper(rec.get("kalkan_id")),
			Input: RiskInput{
				Title: rec.get("title"), Category: rec.get("category"), Description: rec.get("description"),
				Owner: rec.get("owner"), Treatment: rec.get("treatment"),
				TreatmentPlan: rec.get("treatment_plan"), ResidualLevel: rec.get("residual_level"),
				Status: rec.get("status"), AcceptanceJustification: rec.get("acceptance_justification"),
				Assets: upper(splitList(rec.get("assets"))),
			},
			Likelihood:         rec.get("likelihood"),
			Impact:             rec.get("impact"),
			Score:              rec.get("score"),
			Controls:           upper(splitList(rec.get("controls"))),
			Vulnerabilities:    upper(splitList(rec.get("vulnerabilities"))),
			HasVulnerabilities: hasVulns,
			HasControls:        hasControls,
		})
	}
	return rows, nil
}

// RiskImportItem is what the import does to one risk, with its link changes.
type RiskImportItem struct {
	ImportItem
	ControlsAdded          []string `json:"controlsAdded"`
	ControlsRemoved        []string `json:"controlsRemoved"`
	VulnerabilitiesAdded   []string `json:"vulnerabilitiesAdded"`
	VulnerabilitiesRemoved []string `json:"vulnerabilitiesRemoved"`
	request                client.ComplianceRiskRequest
	fieldsChanged          bool
	controlIDs             []string
	setControls            bool
	vulnerabilityIDs       []string
	setVulnerabilities     bool
}

// RiskImportPlan is the import of one risk file, in ascending number of the Kalkan keys.
type RiskImportPlan struct {
	Items []RiskImportItem `json:"items"`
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
	DryRun  bool             `json:"dryRun"`
	Applied int              `json:"applied"`
	Counts  ImportCounts     `json:"counts"`
	Items   []RiskImportItem `json:"items"`
}

// Report is the --json result of the plan; applied is the number of risks written.
func (p RiskImportPlan) Report(dryRun bool, applied int) RiskImportReport {
	return RiskImportReport{DryRun: dryRun, Applied: applied, Counts: p.Counts(), Items: p.Items}
}

// RiskImportData is what a risk file is checked against: the risks, assets, controls and members
// of the organization, and the vulnerabilities the file names, found by exact key (a key absent
// from the map was not found). Members is read only when an owner of the file is not a user id.
type RiskImportData struct {
	Risks           []client.ComplianceRisk
	Assets          []client.ComplianceAsset
	Controls        []client.ComplianceControlListItem
	Vulnerabilities map[string]client.Vulnerability
	Members         []client.Member
}

// importOwners resolves the owners of a risk or an asset file, each distinct value once: a user id
// is used as it is, as the API judges it; an e-mail is matched, case ignored, against the members.
type importOwners struct {
	members []client.Member
	ids     map[string]string
	errs    map[string]error
}

func newImportOwners(members []client.Member) *importOwners {
	return &importOwners{members: members, ids: map[string]string{}, errs: map[string]error{}}
}

// resolve returns the user id ref names, or the problem with it.
func (o *importOwners) resolve(ref string) (string, error) {
	key := strings.ToLower(strings.TrimSpace(ref))
	if id, ok := o.ids[key]; ok {
		return id, nil
	}
	if err, ok := o.errs[key]; ok {
		return "", err
	}
	if userinput.IsID(key) {
		o.ids[key] = strings.TrimSpace(ref)
		return o.ids[key], nil
	}
	m, err := organization.FindMember(o.members, "the organization", ref)
	if err != nil {
		o.errs[key] = err
		return "", err
	}
	o.ids[key] = m.UserID
	return m.UserID, nil
}

// ValidateRiskImport checks every row and returns the plan. A row with a malformed or repeated
// Kalkan key, an invalid value, a score that is not likelihood × impact, no asset, an asset that is
// not imported, an owner who is not a member of the organization, a control key no control of the organization has or a vulnerability key no
// vulnerability has refuses the whole file with every problem listed, as does a missing risk whose
// title an existing risk or an earlier new row has (trimmed, case ignored). Kalkan keys are not
// kept: a row is the existing risk whose description notes "Kalkan: <key>", and is otherwise
// created with the next Kazan key and that note. An asset key of a row is mapped through the same
// notes to the asset imported from it (BM-07 links the asset noted "Kalkan: BM-07"); a key no note
// names may still be the Kazan key of an asset. Each risk the file names gets exactly the fields,
// assets of its row, and its controls and vulnerabilities when the file has those columns.
func ValidateRiskImport(rows []RiskRow, d RiskImportData) (RiskImportPlan, error) {
	plan := RiskImportPlan{Items: []RiskImportItem{}}
	imported := newKalkanIndex(d.Risks,
		func(r client.ComplianceRisk) *string { return r.Description },
		func(r client.ComplianceRisk) string { return r.Key })
	titles := newNewNameGuard()
	for _, r := range d.Risks {
		titles.add(r.Title, r.Key)
	}
	assetLinks := newAssetLinkMap(d.Assets)
	owners := newImportOwners(d.Members)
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
		if strings.TrimSpace(in.Owner) != "" {
			id, err := owners.resolve(in.Owner)
			if err != nil {
				bad("owner: %s", err)
			}
			req.OwnerID = id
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
		var controlIDs []string
		for _, k := range row.Controls {
			if ct, ok := controlByKey[k]; ok {
				controlIDs = append(controlIDs, ct.ID)
			} else {
				bad("control %s not found in this organization", guardrail.OneLine(k))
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
			ControlsAdded: []string{}, ControlsRemoved: []string{},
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
		var currentControls []string
		if exists {
			it.ID = current.ID
			it.Key = current.Key
			it.Changed = riskChanges(riskRequest(current), req)
			it.fieldsChanged = len(it.Changed) > 0
			for _, ct := range current.Controls {
				currentControls = append(currentControls, ct.ID)
			}
		}
		if row.HasControls {
			it.controlIDs, it.ControlsAdded, it.ControlsRemoved = controlChanges(d.Controls, currentControls, controlIDs)
			it.setControls = len(it.ControlsAdded) > 0 || len(it.ControlsRemoved) > 0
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
		case it.fieldsChanged || it.setControls || it.setVulnerabilities:
			it.Action = ActionUpdate
			if it.setControls {
				it.Changed = append(it.Changed, "controls")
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
	return plan, nil
}

// controlChanges compares the wanted control ids with the current links and returns the ids to
// send, in the order of the organization's controls, and the keys added and removed.
func controlChanges(controls []client.ComplianceControlListItem, current, wanted []string) ([]string, []string, []string) {
	have, want := setOf(current), setOf(wanted)
	ids, added, removed := []string{}, []string{}, []string{}
	for _, ct := range controls {
		switch {
		case want[ct.ID] && !have[ct.ID]:
			added = append(added, ct.Key)
		case have[ct.ID] && !want[ct.ID]:
			removed = append(removed, ct.Key)
		}
		if want[ct.ID] {
			ids = append(ids, ct.ID)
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
	if !strings.EqualFold(strings.TrimSpace(have.OwnerID), strings.TrimSpace(want.OwnerID)) {
		changed = append(changed, "owner")
	}
	diff("likelihood", strconv.Itoa(have.Likelihood), strconv.Itoa(want.Likelihood))
	diff("impact", strconv.Itoa(have.Impact), strconv.Itoa(want.Impact))
	diff("treatment", have.Treatment, want.Treatment)
	diff("treatmentPlan", deref(have.TreatmentPlan), deref(want.TreatmentPlan))
	diff("residualLevel", deref(have.ResidualLevel), deref(want.ResidualLevel))
	diff("status", have.Status, want.Status)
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

// ownerMembers reads the organization's members on lookup when one of the owners of an import file
// is an e-mail, which only the members resolve, and nil when every owner is a user id or blank.
func ownerMembers(lookup *client.Client, owners []string) ([]client.Member, error) {
	for _, owner := range owners {
		if owner = strings.TrimSpace(owner); owner != "" && !userinput.IsID(owner) {
			return lookup.ListMembers()
		}
	}
	return nil, nil
}

// LoadRiskImport reads, out of --json, the risks, the assets and the controls of the organization
// once each, its members once when an owner of the file is not a user id, and every vulnerability
// the file names through the exact key filter, and validates rows against them. The controls are
// read only when the file has a controls column.
func LoadRiskImport(c *client.Client, rows []RiskRow) (RiskImportPlan, error) {
	lookup := c.Unrecorded()
	existing, err := lookup.ListComplianceRisks(client.ComplianceListQuery{})
	if err != nil {
		return RiskImportPlan{}, err
	}
	allAssets, err := lookup.ListAllComplianceAssets(client.ComplianceListQuery{})
	if err != nil {
		return RiskImportPlan{}, err
	}
	var controls []client.ComplianceControlListItem
	if len(rows) > 0 && rows[0].HasControls {
		controls, err = lookup.ListComplianceControls(client.ComplianceControlQuery{})
		if err != nil {
			return RiskImportPlan{}, err
		}
	}
	owners := make([]string, len(rows))
	for i, row := range rows {
		owners[i] = row.Input.Owner
	}
	members, err := ownerMembers(lookup, owners)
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
		Risks: existing, Assets: allAssets, Controls: controls, Vulnerabilities: vulns, Members: members,
	})
}

// ApplyRiskImport creates the missing risks in ascending number of the Kalkan keys and updates the
// changed ones, and returns how many risks were written. A risk whose fields or links change is sent
// as one update with the version of its detail, read out of --json just before (a created risk
// takes the detail the create answered): a link set the file leaves alone is sent back unchanged. A risk changed between that read and the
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
			it.setControls = len(it.controlIDs) > 0
			it.setVulnerabilities = len(it.vulnerabilityIDs) > 0
			if !it.setControls && !it.setVulnerabilities {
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
		if _, err := c.UpdateComplianceRisk(it.ID, it.updateRequest(detail)); err != nil {
			return applied, fmt.Errorf("risk %s: %w", it.Key, explainStale(err, it.Key))
		}
		applied++
	}
	return applied, nil
}

// updateRequest is the update of the risk detail describes: the file's fields when they changed,
// else the stored ones; the file's controls and vulnerabilities when they changed, else the stored
// ones; and the detail's version.
func (it RiskImportItem) updateRequest(detail client.ComplianceRisk) client.ComplianceRiskUpdateRequest {
	req := client.ComplianceRiskUpdateRequest{
		ComplianceRiskRequest: riskRequest(detail),
		ControlIDs:            detail.ControlIDs,
		VulnerabilityIDs:      detail.VulnerabilityIDs,
		Version:               detail.Version,
	}
	if it.Action == ActionCreate || it.fieldsChanged {
		req.ComplianceRiskRequest = it.request
	}
	if it.setControls {
		req.ControlIDs = it.controlIDs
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
			{"add controls:", it.ControlsAdded}, {"remove controls:", it.ControlsRemoved},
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
