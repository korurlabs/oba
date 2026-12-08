package compliance

import (
	"fmt"
	"io"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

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
