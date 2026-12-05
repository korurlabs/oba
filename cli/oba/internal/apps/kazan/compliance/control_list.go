package compliance

import (
	"fmt"
	"io"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// ListControls reads the controls of the organization in the API's order (category, sort order,
// name), only those of status when it is given.
func ListControls(c *client.Client, status string) ([]client.ComplianceControl, error) {
	if strings.TrimSpace(status) != "" {
		parsed, err := ParseStatus(status)
		if err != nil {
			return nil, err
		}
		status = parsed
	}
	return c.ListComplianceControls(status)
}

// PrintControls writes the controls as a table, or "No controls found." when there are none.
func PrintControls(out io.Writer, controls []client.ComplianceControl) error {
	if len(controls) == 0 {
		_, _ = fmt.Fprintln(out, "No controls found.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "ID\tNAME\tCATEGORY\tWEIGHT\tOUTCOME\tSTATUS")
	for _, ch := range controls {
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%d\t%s\t%s\n", ch.ID, guardrail.OneLine(ch.Name), orDash(ch.Category),
			ch.Weight, guardrail.OneLine(ch.Outcome), guardrail.OneLine(ch.Status))
	}
	return w.Flush()
}
