package compliance

import (
	"fmt"
	"io"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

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

// YesNo is a boolean as command output shows it.
func YesNo(b bool) string {
	if b {
		return "yes"
	}
	return "no"
}
