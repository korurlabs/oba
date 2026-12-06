package compliance

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// applicabilitySchema is the body of PUT /kazan/compliance/requirements/{id}/applicability.
const applicabilitySchema = "ComplianceApplicabilityRequest"

var errNoRequirement = errors.New("requirement is required: its code (A.8.13), key (ISO27001:2022/A.8.13) or id")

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
func ListRequirements(c *client.Client, q client.ComplianceRequirementQuery) ([]client.ComplianceRequirementListItem, error) {
	return c.ListComplianceRequirements(q)
}

// PrintRequirements writes the SoA rows as a table, or "No requirements found." when there are none.
func PrintRequirements(out io.Writer, requirements []client.ComplianceRequirementListItem) error {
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
func PrintRequirement(out io.Writer, r client.ComplianceRequirementListItem) {
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-22s %s\n", label, value)
	}
	line("Code:", guardrail.OneLine(r.Code))
	line("Title:", guardrail.OneLine(r.Title))
	line("Framework:", guardrail.OneLine(r.FrameworkKey))
	line("Theme:", orDash(r.Theme))
	line("Applicable:", YesNo(r.Applicable))
	if r.Justification != nil && *r.Justification != "" {
		line(JustificationLabel(r.Applicable)+":", guardrail.OneLine(*r.Justification))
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
func RequirementLabel(r client.ComplianceRequirementListItem) string {
	return guardrail.OneLine(r.Code) + " " + guardrail.OneLine(r.Title)
}

// JustificationLabel names the justification of a requirement as ISO/IEC 27001 6.1.3 d) asks for it:
// the reason for including an applicable requirement, or the justification for excluding one.
func JustificationLabel(applicable bool) string {
	if applicable {
		return "Reason for inclusion"
	}
	return "Justification"
}

// ApplicabilityFields are the fields of the applicability request, in the order of the backend record.
func ApplicabilityFields(doc *apidocs.Doc) ([]apidocs.Field, error) {
	return doc.Fields(applicabilitySchema)
}

// LoadApplicabilityFields reads the fields of the applicability request from the API, through c; a
// failure is a FieldListError.
func LoadApplicabilityFields(c *client.Client) ([]apidocs.Field, error) {
	doc, err := apidocs.FetchDoc(c)
	if err != nil {
		return nil, err
	}
	fields, err := ApplicabilityFields(doc)
	if err != nil {
		return nil, apidocs.FieldListError(c.BaseURL, err)
	}
	return fields, nil
}

// ApplicabilityFieldSection is the help section that lists the applicability fields from the API,
// through c, as a template. Without the API it gives the reason instead, so that help still prints.
func ApplicabilityFieldSection(c *client.Client) string {
	fields, err := LoadApplicabilityFields(c)
	if err != nil {
		return fmt.Sprintf("Fields unavailable: %v.", err)
	}
	heading := fmt.Sprintf("Fields, from %s%s:", strings.TrimRight(c.BaseURL, "/"), apidocs.Path)
	return heading + "\n\n" + apidocs.Template(fields, true)
}

// CheckRequirementRef refuses an empty requirement reference before stdin is read or any call is made.
func CheckRequirementRef(ref string) error {
	if strings.TrimSpace(ref) == "" {
		return errNoRequirement
	}
	return nil
}

// SetApplicability checks the keys of obj against fields, resolves the requirement ref names
// (narrowed to frameworkKey when set) and sends body, the text obj was parsed from, as it is. The API
// alone judges the values, so a justification reaches it whether the requirement applies or not, and
// an exclusion without one gets the API's own refusal. It returns the recomputed requirement.
func SetApplicability(c *client.Client, fields []apidocs.Field, ref, frameworkKey string, body json.RawMessage,
	obj map[string]json.RawMessage) (client.ComplianceRequirementDetail, error) {
	if err := CheckRequirementRef(ref); err != nil {
		return client.ComplianceRequirementDetail{}, err
	}
	if err := apidocs.CheckKeys(obj, fields); err != nil {
		return client.ComplianceRequirementDetail{}, err
	}
	r, err := ResolveRequirement(c, ref, frameworkKey)
	if err != nil {
		return client.ComplianceRequirementDetail{}, err
	}
	return c.SetComplianceRequirementApplicability(r.ID, body)
}

// ResolveRequirement finds the requirement arg names: its id, its key (ISO27001:2022/A.8.13) or its
// code (A.8.13). The list has no id, key or code filter and is one small unpaged list, so it is read
// whole, narrowed to frameworkKey through the exact frameworkKey filter when one is given, and
// matched locally in that order: an id, else a key, else a code, each equal with case ignored and
// never in part, so A.8.1 never finds A.8.13. The read stays out of --json.
func ResolveRequirement(c *client.Client, arg, frameworkKey string) (client.ComplianceRequirementListItem, error) {
	arg = strings.TrimSpace(arg)
	if arg == "" {
		return client.ComplianceRequirementListItem{}, errNoRequirement
	}
	q := client.ComplianceRequirementQuery{FrameworkKey: strings.TrimSpace(frameworkKey)}
	requirements, err := c.Unrecorded().ListComplianceRequirements(q)
	if err != nil {
		return client.ComplianceRequirementListItem{}, err
	}
	return matchRequirement(requirements, arg)
}

// matchRequirement picks the requirement arg names: an id, else a key (it has a slash), else a code.
// None exits 2 as the API's not found would. A code found in several frameworks is refused with the
// candidates' ids and keys, so that the id, the key or --framework picks one.
func matchRequirement(requirements []client.ComplianceRequirementListItem, arg string) (client.ComplianceRequirementListItem, error) {
	var matches []client.ComplianceRequirementListItem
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
		return client.ComplianceRequirementListItem{}, &client.APIError{
			Status:  http.StatusNotFound,
			Code:    client.CodeComplianceRequirementNotFound,
			Message: fmt.Sprintf("requirement %s not found", guardrail.OneLine(arg)),
		}
	default:
		lines := make([]string, len(matches))
		for i, r := range matches {
			lines[i] = fmt.Sprintf("  %s  %s", r.ID, guardrail.OneLine(r.Key))
		}
		return client.ComplianceRequirementListItem{}, fmt.Errorf("%d requirements have %s %s, so it is ambiguous; pass the id, "+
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
