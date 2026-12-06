package compliance

import (
	"errors"
	"fmt"
	"io"
	"net/http"
	"strconv"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/vulnerability"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

// RiskLabel names a risk in command output with its key, its title and its id.
func RiskLabel(r client.ComplianceRisk) string {
	return fmt.Sprintf("%s %q (%s)", guardrail.OneLine(r.Key), guardrail.OneLine(r.Title), r.ID)
}

func risks(c *client.Client) keyed[client.ComplianceRisk] {
	return keyed[client.ComplianceRisk]{
		kind: "risk", code: client.CodeComplianceRiskNotFound, example: "RSK-07", list: c.Unrecorded().ListComplianceRisks,
		id:    func(r client.ComplianceRisk) string { return r.ID },
		key:   func(r client.ComplianceRisk) string { return r.Key },
		label: RiskLabel,
	}
}

// ResolveRisk finds the risk arg names: a key, such as RSK-07, through the exact key filter of the
// risk list, or an id. The read stays out of --json.
func ResolveRisk(c *client.Client, arg string) (client.ComplianceRisk, error) {
	return risks(c).resolve(arg)
}

// ResolveVulnerability finds the vulnerability key names, such as KVE-03, through the exact key
// filter of the vulnerability list; a key no vulnerability has exits 2 with KAZ_NOT_021. The read
// stays out of --json.
func ResolveVulnerability(c *client.Client, key string) (client.Vulnerability, error) {
	return vulnerability.Resolve(c, key)
}

// frameworkRequirements reads the requirements of framework once, out of --json. A framework with
// no requirements is refused as not found (exit 2).
func frameworkRequirements(c *client.Client, framework string) ([]client.ComplianceRequirement, error) {
	framework = strings.TrimSpace(framework)
	if framework == "" {
		return nil, errors.New("--framework cannot be empty")
	}
	requirements, err := c.Unrecorded().ListComplianceRequirements(client.ComplianceRequirementQuery{FrameworkKey: framework})
	if err != nil {
		return nil, err
	}
	if len(requirements) == 0 {
		return nil, &client.APIError{Status: http.StatusNotFound, Code: client.CodeComplianceFrameworkNotFound,
			Message: fmt.Sprintf("framework %s not found", framework)}
	}
	return requirements, nil
}

// RiskFilter is what risk list narrows the register to; an empty field filters nothing. Asset,
// Requirement and Vulnerability are keys or codes, resolved exactly to the id the API filters by;
// Requirement is a code of Framework.
type RiskFilter struct {
	Search, Key, Status, Treatment, Approval, Owner string
	Asset, Requirement, Vulnerability, Framework    string
	SortBy, SortDir                                 string
}

// Check refuses a malformed filter before any call.
func (f RiskFilter) Check() error {
	_, err := f.query()
	return err
}

func (f RiskFilter) query() (client.ComplianceListQuery, error) {
	q := client.ComplianceListQuery{Filters: map[string]string{}}
	if err := searchFilter(q.Filters, f.Search); err != nil {
		return q, err
	}
	key, err := ParseKey(f.Key)
	if err != nil {
		return q, err
	}
	q.Filters["key"] = key
	for _, e := range []struct {
		name, raw string
		values    []string
	}{
		{"status", f.Status, RiskStatuses}, {"treatment", f.Treatment, RiskTreatments},
		{"approval", f.Approval, RiskApprovals},
	} {
		if err := enumFilter(q.Filters, e.name, e.raw, e.values); err != nil {
			return q, err
		}
	}
	owner := strings.TrimSpace(f.Owner)
	if err := checkLength("--owner", owner, maxOwnerRoleLength); err != nil {
		return q, err
	}
	q.Filters["ownerRole"] = owner
	q.SortBy, q.SortDirection, err = ParseSort(f.SortBy, f.SortDir, RiskSortFields)
	return q, err
}

// Query checks the filter and returns the API's query for it, with the asset, requirement and
// vulnerability resolved to their ids by exact key or code.
func (f RiskFilter) Query(c *client.Client) (client.ComplianceListQuery, error) {
	q, err := f.query()
	if err != nil {
		return q, err
	}
	if strings.TrimSpace(f.Asset) != "" {
		a, err := ResolveAsset(c, f.Asset)
		if err != nil {
			return q, err
		}
		q.Filters["assetId"] = a.ID
	}
	if strings.TrimSpace(f.Requirement) != "" {
		catalogue, err := frameworkRequirements(c, f.Framework)
		if err != nil {
			return q, err
		}
		r, err := matchRequirement(catalogue, strings.TrimSpace(f.Requirement))
		if err != nil {
			return q, err
		}
		q.Filters["requirementId"] = r.ID
	}
	if strings.TrimSpace(f.Vulnerability) != "" {
		v, err := ResolveVulnerability(c, f.Vulnerability)
		if err != nil {
			return q, err
		}
		q.Filters["vulnerabilityId"] = v.ID
	}
	return q, nil
}

// ListRisks reads the risks that match q.
func ListRisks(c *client.Client, q client.ComplianceListQuery) ([]client.ComplianceRisk, error) {
	return c.ListComplianceRisks(q)
}

// PrintRisks writes the risks as a table, or "No risks found." when there are none.
func PrintRisks(out io.Writer, list []client.ComplianceRisk) error {
	if len(list) == 0 {
		_, _ = fmt.Fprintln(out, "No risks found.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KEY\tSCORE\tLEVEL\tL×I\tTREATMENT\tRESIDUAL\tSTATUS\tAPPROVAL\tOWNER\tASSETS\tTITLE")
	for _, r := range list {
		keys := make([]string, len(r.Assets))
		for i, a := range r.Assets {
			keys[i] = a.Key
		}
		_, _ = fmt.Fprintf(w, "%s\t%d\t%s\t%d×%d\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n", guardrail.OneLine(r.Key), r.Score,
			guardrail.OneLine(r.Level), r.Likelihood, r.Impact, guardrail.OneLine(r.Treatment), orDash(r.ResidualLevel),
			guardrail.OneLine(r.Status), guardrail.OneLine(r.Approval), guardrail.OneLine(r.OwnerRole), joinKeys(keys),
			guardrail.OneLine(r.Title))
	}
	return w.Flush()
}

// PrintRisk writes every field of one risk, its assets, requirements, derived controls and
// vulnerabilities.
func PrintRisk(out io.Writer, r client.ComplianceRisk) {
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-16s %s\n", label, value)
	}
	line("Key:", guardrail.OneLine(r.Key))
	line("Title:", guardrail.OneLine(r.Title))
	line("ID:", r.ID)
	line("Category:", orDash(r.Category))
	line("Owner:", guardrail.OneLine(r.OwnerRole))
	line("Score:", fmt.Sprintf("%d (%s), likelihood %d × impact %d", r.Score, guardrail.OneLine(r.Level), r.Likelihood, r.Impact))
	line("Treatment:", guardrail.OneLine(r.Treatment))
	line("Residual:", orDash(r.ResidualLevel))
	line("Status:", guardrail.OneLine(r.Status))
	approval := guardrail.OneLine(r.Approval)
	if r.ApprovedOn != nil {
		approval += " on " + guardrail.OneLine(*r.ApprovedOn)
	}
	if r.ApprovedBy != nil && *r.ApprovedBy != "" {
		approval += " by " + guardrail.OneLine(*r.ApprovedBy)
	}
	line("Approval:", approval)
	if r.AcceptanceJustification != nil && *r.AcceptanceJustification != "" {
		line("Acceptance:", guardrail.OneLine(*r.AcceptanceJustification))
	}
	section := func(label string, rows []string) {
		if len(rows) == 0 {
			line(label, "-")
			return
		}
		line(label, "")
		for _, row := range rows {
			_, _ = fmt.Fprintln(out, "  "+row)
		}
	}
	var rows []string
	for _, a := range r.Assets {
		rows = append(rows, fmt.Sprintf("%s  %s  %s", guardrail.OneLine(a.Key), guardrail.OneLine(a.Criticality), guardrail.OneLine(a.Name)))
	}
	section("Assets:", rows)
	rows = nil
	for _, q := range r.Requirements {
		rows = append(rows, fmt.Sprintf("%s  %s", guardrail.OneLine(q.Code), guardrail.OneLine(q.Title)))
	}
	section("Requirements:", rows)
	rows = nil
	for _, ct := range r.Controls {
		rows = append(rows, fmt.Sprintf("%s  %s  %s", guardrail.OneLine(ct.Key), guardrail.OneLine(ct.Outcome), guardrail.OneLine(ct.Name)))
	}
	section("Controls:", rows)
	rows = nil
	for _, v := range r.Vulnerabilities {
		rows = append(rows, fmt.Sprintf("%s  %s  %s  %s", guardrail.OneLine(v.Key), guardrail.OneLine(v.Severity),
			guardrail.OneLine(v.Status), guardrail.OneLine(v.Title)))
	}
	section("Vulnerabilities:", rows)
	if r.Description != nil && *r.Description != "" {
		_, _ = fmt.Fprintf(out, "\nDescription:\n%s\n", guardrail.Sanitize(*r.Description))
	}
	if r.TreatmentPlan != nil && *r.TreatmentPlan != "" {
		_, _ = fmt.Fprintf(out, "\nTreatment plan:\n%s\n", guardrail.Sanitize(*r.TreatmentPlan))
	}
	if r.UpdatedAt != "" {
		_, _ = fmt.Fprintln(out)
		line("Updated:", dates.FormatInstant(r.UpdatedAt))
	}
}

// RiskInput is a risk's fields as the user or a file gives them. Assets are asset keys, at least
// one. Approval is DRAFT unless given; APPROVED needs ApprovedOn and ApprovedBy, DRAFT refuses
// them; ACCEPTANCE needs AcceptanceJustification.
type RiskInput struct {
	Title, Category, Description, OwnerRole string
	Likelihood, Impact                      int
	Treatment, TreatmentPlan, ResidualLevel string
	Status, Approval, ApprovedOn            string
	ApprovedBy, AcceptanceJustification     string
	Assets                                  []string
}

// Request checks every field before any call and builds the API body without the asset ids, which
// the caller resolves. All problems are reported together.
func (in RiskInput) Request() (client.ComplianceRiskRequest, error) {
	var problems []string
	add := func(err error) {
		if err != nil {
			problems = append(problems, err.Error())
		}
	}
	req := client.ComplianceRiskRequest{
		Title:                   strings.TrimSpace(in.Title),
		Category:                optionalTrimmed(in.Category),
		Description:             optionalTrimmed(in.Description),
		OwnerRole:               strings.TrimSpace(in.OwnerRole),
		Likelihood:              in.Likelihood,
		Impact:                  in.Impact,
		TreatmentPlan:           optionalTrimmed(in.TreatmentPlan),
		ApprovedBy:              optionalTrimmed(in.ApprovedBy),
		AcceptanceJustification: optionalTrimmed(in.AcceptanceJustification),
		AssetIDs:                []string{},
	}
	enum := func(flag, raw string, values []string) string {
		if strings.TrimSpace(raw) == "" {
			problems = append(problems, flag+" is required")
			return ""
		}
		v, err := parseEnum(strings.TrimPrefix(flag, "--"), raw, values)
		add(err)
		return v
	}
	add(checkRequiredText("--title", req.Title, maxTitleLength))
	add(checkLength("--category", deref(req.Category), maxCategoryLength))
	add(checkLength("--description", deref(req.Description), maxMarkdownLength))
	add(checkRequiredText("--owner", req.OwnerRole, maxOwnerRoleLength))
	add(checkRange("--likelihood", in.Likelihood, minRiskValue, maxRiskValue))
	add(checkRange("--impact", in.Impact, minRiskValue, maxRiskValue))
	req.Treatment = enum("--treatment", in.Treatment, RiskTreatments)
	add(checkLength("--treatment-plan", deref(req.TreatmentPlan), maxMarkdownLength))
	if strings.TrimSpace(in.ResidualLevel) != "" {
		v, err := parseEnum("residual level", in.ResidualLevel, RiskLevels)
		add(err)
		req.ResidualLevel = &v
	}
	req.Status = enum("--status", in.Status, RiskStatuses)
	approval := in.Approval
	if strings.TrimSpace(approval) == "" {
		approval = "DRAFT"
	}
	req.Approval = enum("--approval", approval, RiskApprovals)
	approvedOn, err := optionalDate("--approved-on", in.ApprovedOn)
	add(err)
	req.ApprovedOn = approvedOn
	add(checkLength("--approved-by", deref(req.ApprovedBy), maxApprovedByLength))
	add(checkLength("--acceptance-justification", deref(req.AcceptanceJustification), maxReasonLength))
	switch req.Approval {
	case "APPROVED":
		if req.ApprovedOn == nil || req.ApprovedBy == nil {
			problems = append(problems, "an APPROVED risk needs --approved-on and --approved-by")
		}
	case "DRAFT":
		if req.ApprovedOn != nil || req.ApprovedBy != nil {
			problems = append(problems, "a DRAFT risk takes no --approved-on or --approved-by; use --approval approved")
		}
	}
	if req.Treatment == "ACCEPTANCE" && req.AcceptanceJustification == nil {
		problems = append(problems, "treatment ACCEPTANCE needs --acceptance-justification")
	}
	if len(in.Assets) == 0 {
		problems = append(problems, "a risk needs at least one asset: --asset BM-03")
	}
	for _, a := range in.Assets {
		if !storedKeyPattern.MatchString(strings.ToUpper(strings.TrimSpace(a))) {
			problems = append(problems, fmt.Sprintf("%q is not an asset key, such as BM-03", guardrail.OneLine(a)))
		}
	}
	if len(problems) > 0 {
		return client.ComplianceRiskRequest{}, errors.New(strings.Join(problems, "; "))
	}
	return req, nil
}

// riskInput is the stored risk as an input, so that an update can lay the given fields over it.
func riskInput(r client.ComplianceRisk) RiskInput {
	keys := make([]string, len(r.Assets))
	for i, a := range r.Assets {
		keys[i] = a.Key
	}
	return RiskInput{
		Title: r.Title, Category: deref(r.Category), Description: deref(r.Description), OwnerRole: r.OwnerRole,
		Likelihood: r.Likelihood, Impact: r.Impact, Treatment: r.Treatment, TreatmentPlan: deref(r.TreatmentPlan),
		ResidualLevel: deref(r.ResidualLevel), Status: r.Status, Approval: r.Approval,
		ApprovedOn: deref(r.ApprovedOn), ApprovedBy: deref(r.ApprovedBy),
		AcceptanceJustification: deref(r.AcceptanceJustification), Assets: keys,
	}
}

// riskRequest is the stored risk as the API body, as it is, with its asset ids: what an import
// compares the file with.
func riskRequest(r client.ComplianceRisk) client.ComplianceRiskRequest {
	req := client.ComplianceRiskRequest{
		Title: r.Title, Category: r.Category, Description: r.Description, OwnerRole: r.OwnerRole,
		Likelihood: r.Likelihood, Impact: r.Impact, Treatment: r.Treatment, TreatmentPlan: r.TreatmentPlan,
		ResidualLevel: r.ResidualLevel, Status: r.Status, Approval: r.Approval, ApprovedOn: r.ApprovedOn,
		ApprovedBy: r.ApprovedBy, AcceptanceJustification: r.AcceptanceJustification, AssetIDs: []string{},
	}
	for _, a := range r.Assets {
		req.AssetIDs = append(req.AssetIDs, a.ID)
	}
	return req
}

// resolveAssetIDs resolves asset keys to ids, each through the exact key filter.
func resolveAssetIDs(c *client.Client, keys []string) ([]string, error) {
	list, err := assets(c).resolveAll(keys)
	if err != nil {
		return nil, err
	}
	ids := make([]string, len(list))
	for i, a := range list {
		ids[i] = a.ID
	}
	return ids, nil
}

// CreateRisk checks in, resolves its assets by exact key and creates the risk.
func CreateRisk(c *client.Client, in RiskInput) (client.ComplianceRisk, error) {
	req, err := in.Request()
	if err != nil {
		return client.ComplianceRisk{}, err
	}
	if req.AssetIDs, err = resolveAssetIDs(c, in.Assets); err != nil {
		return client.ComplianceRisk{}, err
	}
	return c.CreateComplianceRisk(req)
}

// RiskUpdate holds the fields to change; a nil field keeps its value. An empty text field clears
// it. Assets, when not nil, replaces the risk's assets.
type RiskUpdate struct {
	Title, Category, Description, OwnerRole  *string
	Likelihood, Impact                       *int
	Treatment, TreatmentPlan, ResidualLevel  *string
	Status, Approval, ApprovedOn, ApprovedBy *string
	AcceptanceJustification                  *string
	Assets                                   []string
}

func (u RiskUpdate) empty() bool {
	return u.Title == nil && u.Category == nil && u.Description == nil && u.OwnerRole == nil &&
		u.Likelihood == nil && u.Impact == nil && u.Treatment == nil && u.TreatmentPlan == nil &&
		u.ResidualLevel == nil && u.Status == nil && u.Approval == nil && u.ApprovedOn == nil &&
		u.ApprovedBy == nil && u.AcceptanceJustification == nil && u.Assets == nil
}

// CheckUpdate refuses an update with no field before any call.
func (u RiskUpdate) CheckUpdate() error {
	if u.empty() {
		return terminal.ErrNothingToUpdate
	}
	return nil
}

// Merge lays the given fields of u over in. Setting the approval to DRAFT without approval fields
// clears the stored date and approvers.
func (u RiskUpdate) Merge(in RiskInput) RiskInput {
	set := func(dst *string, src *string) {
		if src != nil {
			*dst = *src
		}
	}
	set(&in.Title, u.Title)
	set(&in.Category, u.Category)
	set(&in.Description, u.Description)
	set(&in.OwnerRole, u.OwnerRole)
	if u.Likelihood != nil {
		in.Likelihood = *u.Likelihood
	}
	if u.Impact != nil {
		in.Impact = *u.Impact
	}
	set(&in.Treatment, u.Treatment)
	set(&in.TreatmentPlan, u.TreatmentPlan)
	set(&in.ResidualLevel, u.ResidualLevel)
	set(&in.Status, u.Status)
	set(&in.Approval, u.Approval)
	set(&in.ApprovedOn, u.ApprovedOn)
	set(&in.ApprovedBy, u.ApprovedBy)
	set(&in.AcceptanceJustification, u.AcceptanceJustification)
	if u.Approval != nil && strings.EqualFold(strings.TrimSpace(*u.Approval), "DRAFT") {
		if u.ApprovedOn == nil {
			in.ApprovedOn = ""
		}
		if u.ApprovedBy == nil {
			in.ApprovedBy = ""
		}
	}
	if u.Assets != nil {
		in.Assets = u.Assets
	}
	return in
}

// UpdateRisk reads the risk arg names, lays the given fields over it and sends one PUT with every
// field, the asset ids included.
func UpdateRisk(c *client.Client, arg string, u RiskUpdate) (client.ComplianceRisk, error) {
	if err := u.CheckUpdate(); err != nil {
		return client.ComplianceRisk{}, err
	}
	current, err := ResolveRisk(c, arg)
	if err != nil {
		return client.ComplianceRisk{}, err
	}
	merged := u.Merge(riskInput(current))
	req, err := merged.Request()
	if err != nil {
		return client.ComplianceRisk{}, err
	}
	if u.Assets == nil {
		for _, a := range current.Assets {
			req.AssetIDs = append(req.AssetIDs, a.ID)
		}
	} else if req.AssetIDs, err = resolveAssetIDs(c, merged.Assets); err != nil {
		return client.ComplianceRisk{}, err
	}
	return c.UpdateComplianceRisk(current.ID, req)
}

// DeleteRisk deletes risk r, found with ResolveRisk, with its links.
func DeleteRisk(c *client.Client, r client.ComplianceRisk) error {
	return c.DeleteComplianceRisk(r.ID)
}

// ParseLevelValue reads a likelihood or impact flag or cell, 1 to 5.
func ParseLevelValue(name, raw string) (int, error) {
	n, err := strconv.Atoi(strings.TrimSpace(raw))
	if err != nil {
		return 0, fmt.Errorf("%s must be a whole number from 1 to 5, got %q", name, raw)
	}
	return n, nil
}
