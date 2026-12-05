package compliance

import (
	"fmt"
	"io"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// ListFrameworks reads every framework of the catalogue with the organization's readiness.
func ListFrameworks(c *client.Client) ([]client.ComplianceFramework, error) {
	return c.ListComplianceFrameworks(client.ComplianceFrameworkQuery{})
}

// PrintFrameworks writes the frameworks as a table, or "No frameworks found." when there are none.
func PrintFrameworks(out io.Writer, frameworks []client.ComplianceFramework) error {
	if len(frameworks) == 0 {
		_, _ = fmt.Fprintln(out, "No frameworks found.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KEY\tNAME\tVERSION\tREADINESS\tAPPLICABLE\tMET\tPARTIAL\tNOT MET\tUNKNOWN\tGAPS")
	for _, f := range frameworks {
		r := f.Readiness
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\t%d/%d\t%d\t%d\t%d\t%d\t%d\n", guardrail.OneLine(f.Key),
			guardrail.OneLine(f.Name), guardrail.OneLine(f.Version), ReadinessText(r),
			r.ApplicableCount, r.RequirementCount, r.MetCount, r.PartialCount, r.NotMetCount, r.UnknownCount, r.GapCount)
	}
	return w.Flush()
}

// ReadinessText is the readiness percentage, or "-" when no requirement applies, so that an
// unassessed framework does not read as 0 %.
func ReadinessText(r client.ComplianceReadiness) string {
	if r.ApplicableCount == 0 {
		return "-"
	}
	return fmt.Sprintf("%d%%", r.ReadinessPercentage)
}
