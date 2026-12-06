package compliance

import (
	"errors"
	"fmt"
	"io"
	"net/http"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// maxJustificationLength is the API's limit of an applicability justification.
const maxJustificationLength = 2000

var errNoRequirement = errors.New("requirement is required: its code (A.8.13), key (ISO27001:2022/A.8.13) or id")

var errJustificationRequired = errors.New("--justification is required when --applicable=false: " +
	"say why the requirement does not apply")

// RequirementFilter is what requirement list narrows the SoA to; an empty field filters nothing.
// FrameworkKey is matched exactly by the API, case ignored.
type RequirementFilter struct {
	FrameworkKey string
	Search       string
	Applicable   *bool
}

// Query checks the filter before any call and returns the API's query for it.
func (f RequirementFilter) Query() (client.ComplianceRequirementQuery, error) {
	q := client.ComplianceRequirementQuery{FrameworkKey: strings.TrimSpace(f.FrameworkKey), Applicable: f.Applicable}
	if search := strings.TrimSpace(f.Search); search != "" {
		if err := checkLength("--search", search, maxSearchLen); err != nil {
			return client.ComplianceRequirementQuery{}, err
		}
		q.Search = search
	}
	return q, nil
}

// ListRequirements reads the SoA rows that match q, in the API's order.
func ListRequirements(c *client.Client, q client.ComplianceRequirementQuery) ([]client.ComplianceRequirement, error) {
	return c.ListComplianceRequirements(q)
}

// PrintRequirements writes the SoA rows as a table, or "No requirements found." when there are none.
func PrintRequirements(out io.Writer, requirements []client.ComplianceRequirement) error {
	if len(requirements) == 0 {
		_, _ = fmt.Fprintln(out, "No requirements found.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "CODE\tTITLE\tTHEME\tAPPLICABLE\tSTATUS\tCONTROLS\tJUSTIFICATION")
	for _, r := range requirements {
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\t%s\t%s\t%s\n", guardrail.OneLine(r.Code), guardrail.OneLine(r.Title),
			orDash(r.Theme), YesNo(r.Applicable), orDash(&r.Status), controlKeys(r.Controls), orDash(r.Justification))
	}
	return w.Flush()
}

// PrintRequirement writes one requirement as labelled lines: code, title, theme, applicability with
// its justification, status, linked controls with their outcomes, and what it asks and means in
// practice when the API has them.
func PrintRequirement(out io.Writer, r client.ComplianceRequirement) {
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-14s %s\n", label, value)
	}
	line("Code:", guardrail.OneLine(r.Code))
	line("Title:", guardrail.OneLine(r.Title))
	line("Framework:", guardrail.OneLine(r.FrameworkKey))
	line("Theme:", orDash(r.Theme))
	line("Applicable:", YesNo(r.Applicable))
	if r.Justification != nil && *r.Justification != "" {
		line("Justification:", guardrail.OneLine(*r.Justification))
	}
	line("Status:", orDash(&r.Status))
	if len(r.Controls) == 0 {
		line("Controls:", "-")
	}
	for i, ct := range r.Controls {
		label := ""
		if i == 0 {
			label = "Controls:"
		}
		line(label, fmt.Sprintf("%s %s (%s)", guardrail.OneLine(ct.Key), guardrail.OneLine(ct.Name), guardrail.OneLine(ct.Outcome)))
	}
	if r.Description != nil && *r.Description != "" {
		_, _ = fmt.Fprintf(out, "\nWhat it asks:\n  %s\n", guardrail.OneLine(*r.Description))
	}
	if r.Guidance != nil && *r.Guidance != "" {
		_, _ = fmt.Fprintf(out, "\nIn practice:\n  %s\n", guardrail.OneLine(*r.Guidance))
	}
}

// RequirementLabel names a requirement in command output by its code and title.
func RequirementLabel(r client.ComplianceRequirement) string {
	return guardrail.OneLine(r.Code) + " " + guardrail.OneLine(r.Title)
}

// ApplicabilityInput is what requirement applicability set changes. Requirement is a code, key or
// id as ResolveRequirement reads it; FrameworkKey, when set, narrows the lookup to that framework.
type ApplicabilityInput struct {
	Requirement   string
	FrameworkKey  string
	Applicable    bool
	Justification string
}

// Check refuses the input before any call: no requirement, a justification over the API's limit, or an
// exclusion without a justification.
func (in ApplicabilityInput) Check() error {
	if strings.TrimSpace(in.Requirement) == "" {
		return errNoRequirement
	}
	justification := strings.TrimSpace(in.Justification)
	if err := checkLength("--justification", justification, maxJustificationLength); err != nil {
		return err
	}
	if !in.Applicable && justification == "" {
		return errJustificationRequired
	}
	return nil
}

// SetApplicability resolves the requirement in.Requirement names and records whether it applies to the
// organization; it returns the recomputed SoA row.
func SetApplicability(c *client.Client, in ApplicabilityInput) (client.ComplianceRequirement, error) {
	if err := in.Check(); err != nil {
		return client.ComplianceRequirement{}, err
	}
	r, err := ResolveRequirement(c, in.Requirement, in.FrameworkKey)
	if err != nil {
		return client.ComplianceRequirement{}, err
	}
	req := client.ComplianceApplicabilityRequest{Applicable: in.Applicable}
	if justification := strings.TrimSpace(in.Justification); justification != "" {
		req.Justification = &justification
	}
	return c.SetComplianceRequirementApplicability(r.ID, req)
}

// ResolveRequirement finds the requirement arg names: its id, its key (ISO27001:2022/A.8.13) or its
// code (A.8.13). The list has no id, key or code filter and is one small unpaged list, so it is read
// whole, narrowed to frameworkKey through the exact frameworkKey filter when one is given, and
// matched locally in that order: an id, else a key, else a code, each equal with case ignored and
// never in part, so A.8.1 never finds A.8.13. The read stays out of --json.
func ResolveRequirement(c *client.Client, arg, frameworkKey string) (client.ComplianceRequirement, error) {
	arg = strings.TrimSpace(arg)
	if arg == "" {
		return client.ComplianceRequirement{}, errNoRequirement
	}
	q := client.ComplianceRequirementQuery{FrameworkKey: strings.TrimSpace(frameworkKey)}
	requirements, err := c.Unrecorded().ListComplianceRequirements(q)
	if err != nil {
		return client.ComplianceRequirement{}, err
	}
	return matchRequirement(requirements, arg)
}

// matchRequirement picks the requirement arg names: an id, else a key (it has a slash), else a code.
// None exits 2 as the API's not found would. A code found in several frameworks is refused with the
// candidates' ids and keys, so that the id, the key or --framework picks one.
func matchRequirement(requirements []client.ComplianceRequirement, arg string) (client.ComplianceRequirement, error) {
	var matches []client.ComplianceRequirement
	what := "code"
	switch {
	case userinput.IsID(arg):
		what = "id"
		for _, r := range requirements {
			if strings.EqualFold(r.ID, arg) {
				matches = append(matches, r)
			}
		}
	case strings.Contains(arg, "/"):
		what = "key"
		for _, r := range requirements {
			if strings.EqualFold(r.Key, arg) {
				matches = append(matches, r)
			}
		}
	default:
		for _, r := range requirements {
			if strings.EqualFold(r.Code, arg) {
				matches = append(matches, r)
			}
		}
	}
	switch len(matches) {
	case 1:
		return matches[0], nil
	case 0:
		return client.ComplianceRequirement{}, &client.APIError{
			Status:  http.StatusNotFound,
			Code:    client.CodeComplianceRequirementNotFound,
			Message: fmt.Sprintf("requirement %s not found", guardrail.OneLine(arg)),
		}
	default:
		lines := make([]string, len(matches))
		for i, r := range matches {
			lines[i] = fmt.Sprintf("  %s  %s", r.ID, guardrail.OneLine(r.Key))
		}
		return client.ComplianceRequirement{}, fmt.Errorf("%d requirements have %s %s, so it is ambiguous; pass the id, "+
			"the key or --framework instead:\n%s", len(matches), what, guardrail.OneLine(arg), strings.Join(lines, "\n"))
	}
}

// YesNo is a boolean as command output shows it.
func YesNo(b bool) string {
	if b {
		return "yes"
	}
	return "no"
}

func controlKeys(controls []client.ComplianceRequirementControl) string {
	if len(controls) == 0 {
		return "-"
	}
	keys := make([]string, len(controls))
	for i, ct := range controls {
		keys[i] = guardrail.OneLine(ct.Key)
	}
	return strings.Join(keys, ",")
}
