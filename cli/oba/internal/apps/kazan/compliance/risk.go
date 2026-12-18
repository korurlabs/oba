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
	"github.com/korurlabs/oba-cli/internal/shrine/organization"
)

// RiskLabel names a risk in command output with its key, its title and its id.
func RiskLabel(r client.ComplianceRisk) string {
	return fmt.Sprintf("%s %q (%s)", guardrail.OneLine(r.Key), guardrail.OneLine(r.Title), r.ID)
}

func risks(c *client.Client) keyed[client.ComplianceRisk] {
	lookup := c.Unrecorded()
	return keyed[client.ComplianceRisk]{
		kind: "risk", code: client.CodeComplianceRiskNotFound, example: "KRSK-07",
		find: func(key string) ([]client.ComplianceRisk, error) {
			return lookup.ListComplianceRisks(keyQuery(key))
		},
		get:   lookup.GetComplianceRisk,
		id:    func(r client.ComplianceRisk) string { return r.ID },
		key:   func(r client.ComplianceRisk) string { return r.Key },
		label: RiskLabel,
	}
}

// ResolveRisk reads the detail of the risk arg names, with its link ids and version: a key, such
// as KRSK-07, is found through the exact key filter of the risk list; an id is read directly. The
// reads stay out of --json.
func ResolveRisk(c *client.Client, arg string) (client.ComplianceRisk, error) {
	return risks(c).resolve(arg)
}

// ResolveRiskRow finds the risk arg names as ResolveRisk does, but a key stops at the list row,
// which has no link ids and no version: for a filter that needs only the id.
func ResolveRiskRow(c *client.Client, arg string) (client.ComplianceRisk, error) {
	r, _, err := risks(c).resolveRow(arg)
	return r, err
}

// ResolveVulnerability finds the vulnerability key names, such as KVE-03, through the exact key
// filter of the vulnerability list; a key no vulnerability has exits 2 with KAZ_NOT_021. The read
// stays out of --json.
func ResolveVulnerability(c *client.Client, key string) (client.Vulnerability, error) {
	return vulnerability.Resolve(c, key)
}

// frameworkRequirements reads the requirements of framework once, out of --json. A framework with
// no requirements is refused as not found (exit 2).
func frameworkRequirements(c *client.Client, framework string) ([]client.ComplianceRequirementListItem, error) {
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
// Control, Requirement and Vulnerability are keys or codes, resolved exactly to the id the API
// filters by; Requirement is a code of Framework and keeps the risks with a linked control that
// meets it. Owner is the e-mail or the user id of the risk's owner, resolved against the
// organization's members to the user id the API filters by. ReviewOverdue keeps the risks whose next review date has passed or was never set; when
// false the list is not narrowed by review date at all.
type RiskFilter struct {
	Search, Key, Status, Treatment, Approval, Owner       string
	Asset, Control, Requirement, Vulnerability, Framework string
	SortBy, SortDir                                       string
	ReviewOverdue                                         bool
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
	if f.ReviewOverdue {
		q.Filters["reviewOverdue"] = "true"
	}
	q.SortBy, q.SortDirection, err = ParseSort(f.SortBy, f.SortDir, RiskSortFields)
	return q, err
}

// Query checks the filter and returns the API's query for it, with the owner resolved to a user id
// as ResolveOwner does, and the asset, control, requirement and vulnerability resolved to their
// ids by exact key, id or code.
func (f RiskFilter) Query(c *client.Client) (client.ComplianceListQuery, error) {
	q, err := f.query()
	if err != nil {
		return q, err
	}
	if strings.TrimSpace(f.Owner) != "" {
		id, err := ResolveOwner(c, "--owner", f.Owner)
		if err != nil {
			return q, err
		}
		q.Filters["ownerId"] = id
	}
	if strings.TrimSpace(f.Asset) != "" {
		a, err := ResolveAsset(c, f.Asset)
		if err != nil {
			return q, err
		}
		q.Filters["assetId"] = a.ID
	}
	if strings.TrimSpace(f.Control) != "" {
		ct, err := resolveControlRef(c, f.Control)
		if err != nil {
			return q, err
		}
		q.Filters["controlId"] = ct.ID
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

// ResolveOwner resolves ref, the e-mail or the user id of the owner of a risk, an asset or a
// policy, to the user id: an id is used as it is, an e-mail is matched, case ignored, against the
// organization's members, read out of --json. flag names the input in the error.
func ResolveOwner(c *client.Client, flag, ref string) (string, error) {
	ids, err := organization.ResolveMemberIDs(c, []string{ref})
	if err != nil {
		return "", fmt.Errorf("%s: %w", flag, err)
	}
	if len(ids) == 0 {
		return "", fmt.Errorf("%s cannot be empty", flag)
	}
	return ids[0], nil
}

// ownerName is the owner's name, the owner's id when the user has no name, or "" without an owner.
func ownerName(o client.ComplianceOwner) string {
	return guardrail.PersonName(o.FirstName, o.LastName, o.ID)
}

// approverName is the name of the owner who approved a risk, the user id once the user has no
// name, or "-" when nobody approved it.
func approverName(approver *client.ComplianceOwner) string {
	if approver == nil {
		return "-"
	}
	if name := ownerName(*approver); name != "" {
		return name
	}
	return "-"
}

// The names of the two rating scales of a risk.
const (
	likelihoodScale = "likelihood"
	impactScale     = "impact"
)

// riskRatingLabels names each step of the likelihood and the impact scale, 1 to 5, as the
// organization's risk method defines them, so that a rating reads as "4 Likely" and not as a bare
// number whose meaning the reader has to look up.
var riskRatingLabels = map[string]map[int]string{
	likelihoodScale: {1: "Rare", 2: "Unlikely", 3: "Possible", 4: "Likely", 5: "Almost certain"},
	impactScale:     {1: "Negligible", 2: "Minor", 3: "Moderate", 4: "Major", 5: "Severe"},
}

// ratingLabel is a likelihood or impact rating with the name of its step, such as "4 Likely", or
// the bare number for a value outside the scale.
func ratingLabel(scale string, value int) string {
	label, ok := riskRatingLabels[scale][value]
	if !ok {
		return strconv.Itoa(value)
	}
	return fmt.Sprintf("%d %s", value, label)
}

// ListRisks reads the risks that match q.
func ListRisks(c *client.Client, q client.ComplianceListQuery) ([]client.ComplianceRisk, error) {
	return c.ListComplianceRisks(q)
}

// PrintRisks writes the risks as a table, or "No risks found." when there are none. POSITION holds the
// owner's positions, comma-separated, blank when none is set.
func PrintRisks(out io.Writer, list []client.ComplianceRisk) error {
	if len(list) == 0 {
		_, _ = fmt.Fprintln(out, "No risks found.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KEY\tSCORE\tLEVEL\tL×I\tTREATMENT\tRESIDUAL\tSTATUS\tAPPROVAL\tLAST REVIEW\tNEXT REVIEW\tOWNER\tPOSITION\tASSETS\tTITLE")
	for _, r := range list {
		keys := make([]string, len(r.Assets))
		for i, a := range r.Assets {
			keys[i] = a.Key
		}
		_, _ = fmt.Fprintf(w, "%s\t%d\t%s\t%d×%d\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n", guardrail.OneLine(r.Key), r.Score,
			guardrail.OneLine(r.Level), r.Likelihood, r.Impact, guardrail.OneLine(r.Treatment), orDash(r.ResidualLevel),
			guardrail.OneLine(r.Status), guardrail.OneLine(r.Approval), orDash(r.LastReviewedOn), orDash(r.NextReviewOn),
			ownerName(r.Owner), ownerPositions(r.OwnerPositions), joinKeys(keys), guardrail.OneLine(r.Title))
	}
	return w.Flush()
}

// ownerPositions joins the owner's positions for display, or "" when the owner has none.
func ownerPositions(positions []string) string {
	shown := make([]string, len(positions))
	for i, p := range positions {
		shown[i] = guardrail.OneLine(p)
	}
	return strings.Join(shown, ",")
}

// PrintRisk writes every field of one risk, its assets, the controls that treat it, the
// requirements those controls meet and its vulnerabilities.
func PrintRisk(out io.Writer, r client.ComplianceRisk) {
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-16s %s\n", label, value)
	}
	line("Key:", guardrail.OneLine(r.Key))
	line("Title:", guardrail.OneLine(r.Title))
	line("ID:", r.ID)
	line("Category:", orDash(r.Category))
	line("Owner:", ownerName(r.Owner))
	positions := ownerPositions(r.OwnerPositions)
	if positions == "" {
		positions = "-"
	}
	line("Position:", positions)
	line("Likelihood:", ratingLabel(likelihoodScale, r.Likelihood))
	line("Impact:", ratingLabel(impactScale, r.Impact))
	line("Score:", fmt.Sprintf("%d (%s), likelihood × impact", r.Score, guardrail.OneLine(r.Level)))
	line("Treatment:", guardrail.OneLine(r.Treatment))
	line("Residual:", orDash(r.ResidualLevel))
	line("Status:", guardrail.OneLine(r.Status))
	line("Approval:", guardrail.OneLine(r.Approval))
	line("Approved on:", orDash(r.ApprovedOn))
	line("Approved by:", approverName(r.ApprovedBy))
	line("Last review:", orDash(r.LastReviewedOn))
	nextReview := orDash(r.NextReviewOn)
	if r.ReviewOverdue {
		nextReview += " (overdue)"
	}
	line("Next review:", nextReview)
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
	for _, ct := range r.Controls {
		rows = append(rows, fmt.Sprintf("%s  %s  %s", guardrail.OneLine(ct.Key), guardrail.OneLine(ct.Outcome), guardrail.OneLine(ct.Name)))
	}
	section("Controls:", rows)
	rows = nil
	for _, q := range r.Requirements {
		rows = append(rows, fmt.Sprintf("%s  %s", guardrail.OneLine(q.Code), guardrail.OneLine(q.Title)))
	}
	section("Requirements:", rows) // derived from the controls, never linked directly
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

// RiskInput is a risk as one row of a risk import file gives it. Owner is the e-mail or the user id
// of the user who owns the risk. Assets are asset keys, at least one: Kalkan keys, such as BM-03, or Kazan keys.
// ACCEPTANCE needs AcceptanceJustification. There is no approval: only the risk's owner approves it, with risk approve.
type RiskInput struct {
	Title, Category, Description, Owner     string
	Likelihood, Impact                      int
	Treatment, TreatmentPlan, ResidualLevel string
	Status, AcceptanceJustification         string
	Assets                                  []string
}

// Request checks every field before any call and builds the API body without the owner's user id
// and the asset ids, which the caller resolves. All problems are reported together, each naming the file's column.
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
		Likelihood:              in.Likelihood,
		Impact:                  in.Impact,
		TreatmentPlan:           optionalTrimmed(in.TreatmentPlan),
		AcceptanceJustification: optionalTrimmed(in.AcceptanceJustification),
		AssetIDs:                []string{},
	}
	enum := func(column, raw string, values []string) string {
		if strings.TrimSpace(raw) == "" {
			problems = append(problems, column+" is required")
			return ""
		}
		v, err := parseEnum(column, raw, values)
		add(err)
		return v
	}
	add(checkRequiredText("title", req.Title, maxTitleLength))
	add(checkLength("category", deref(req.Category), maxCategoryLength))
	add(checkLength("description", deref(req.Description), maxMarkdownLength))
	if strings.TrimSpace(in.Owner) == "" {
		problems = append(problems, "owner is required: the e-mail or the user id of the risk's owner")
	}
	add(checkRange("likelihood", in.Likelihood, minRiskValue, maxRiskValue))
	add(checkRange("impact", in.Impact, minRiskValue, maxRiskValue))
	req.Treatment = enum("treatment", in.Treatment, RiskTreatments)
	add(checkLength("treatment_plan", deref(req.TreatmentPlan), maxMarkdownLength))
	if strings.TrimSpace(in.ResidualLevel) != "" {
		v, err := parseEnum("residual_level", in.ResidualLevel, RiskLevels)
		add(err)
		req.ResidualLevel = &v
	}
	req.Status = enum("status", in.Status, RiskStatuses)
	add(checkLength("acceptance_justification", deref(req.AcceptanceJustification), maxReasonLength))
	if req.Treatment == "ACCEPTANCE" && req.AcceptanceJustification == nil {
		problems = append(problems, "treatment ACCEPTANCE needs an acceptance_justification")
	}
	if len(in.Assets) == 0 {
		problems = append(problems, "a risk needs at least one asset in the assets column, such as BM-03")
	}
	for _, a := range in.Assets {
		if _, ok := kalkanNumber(strings.ToUpper(strings.TrimSpace(a))); !ok {
			problems = append(problems, fmt.Sprintf("%q is not an asset key, such as BM-03", guardrail.OneLine(a)))
		}
	}
	if len(problems) > 0 {
		return client.ComplianceRiskRequest{}, errors.New(strings.Join(problems, "; "))
	}
	return req, nil
}

// riskRequest is the stored risk as the API body, as it is, with its asset ids: what an import
// compares the file with.
func riskRequest(r client.ComplianceRisk) client.ComplianceRiskRequest {
	req := client.ComplianceRiskRequest{
		Title: r.Title, Category: r.Category, Description: r.Description, OwnerID: r.Owner.ID,
		Likelihood: r.Likelihood, Impact: r.Impact, Treatment: r.Treatment, TreatmentPlan: r.TreatmentPlan,
		ResidualLevel: r.ResidualLevel, Status: r.Status, AcceptanceJustification: r.AcceptanceJustification,
		AssetIDs: []string{},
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
