package compliance

import (
	"fmt"
	"io"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// ControlFilter is what control list narrows the controls to; an empty field filters nothing.
// Status is a status as ParseStatus takes it; Search is passed to the API's search, which matches
// the key or the name in part; Key matches one key exactly, case ignored.
type ControlFilter struct {
	Status string
	Search string
	Key    string
}

// Query checks the filter before any call and returns the API's query for it.
func (f ControlFilter) Query() (client.ComplianceControlQuery, error) {
	var q client.ComplianceControlQuery
	if strings.TrimSpace(f.Status) != "" {
		status, err := ParseStatus(f.Status)
		if err != nil {
			return client.ComplianceControlQuery{}, err
		}
		q.Status = status
	}
	if search := strings.TrimSpace(f.Search); search != "" {
		if err := checkLength("--search", search, maxSearchLen); err != nil {
			return client.ComplianceControlQuery{}, err
		}
		q.Search = search
	}
	key, err := ParseKey(f.Key)
	if err != nil {
		return client.ComplianceControlQuery{}, err
	}
	q.Key = key
	return q, nil
}

// ListControls reads the controls of the organization in the API's order (category, then number),
// only those that match every field of q.
func ListControls(c *client.Client, q client.ComplianceControlQuery) ([]client.ComplianceControlListItem, error) {
	return c.ListComplianceControls(q)
}

// PrintControls writes the controls as a table, or "No controls found." when there are none.
func PrintControls(out io.Writer, controls []client.ComplianceControlListItem) error {
	if len(controls) == 0 {
		_, _ = fmt.Fprintln(out, "No controls found.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KEY\tID\tNAME\tCATEGORY\tWEIGHT\tOUTCOME\tSTATUS")
	for _, ch := range controls {
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\t%d\t%s\t%s\n", orDash(&ch.Key), ch.ID, guardrail.OneLine(ch.Name),
			orDash(ch.Category), ch.Weight, guardrail.OneLine(ch.Outcome), guardrail.OneLine(ch.Status))
	}
	return w.Flush()
}
