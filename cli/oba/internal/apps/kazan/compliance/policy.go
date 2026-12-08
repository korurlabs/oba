package compliance

import (
	"fmt"
	"io"
	"strconv"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// PolicySortFields are the sortBy values of the policy list; key sorts by number.
var PolicySortFields = []string{"key", "title", "reviewIntervalMonths", "lastReviewedOn", "nextReviewOn", "updatedAt"}

// PolicyLabel names a policy in command output with its key, its title and its id.
func PolicyLabel(p client.CompliancePolicy) string {
	return fmt.Sprintf("%s %q (%s)", guardrail.OneLine(p.Key), guardrail.OneLine(p.Title), p.ID)
}

func policies(c *client.Client) keyed[client.CompliancePolicy] {
	lookup := c.Unrecorded()
	return keyed[client.CompliancePolicy]{
		kind: "policy", plural: "policies", code: client.CodeCompliancePolicyNotFound, example: "KPOL-07",
		find: func(key string) ([]client.CompliancePolicy, error) {
			return lookup.ListCompliancePolicies(keyQuery(key))
		},
		get:   lookup.GetCompliancePolicy,
		id:    func(p client.CompliancePolicy) string { return p.ID },
		key:   func(p client.CompliancePolicy) string { return p.Key },
		label: PolicyLabel,
	}
}

// ResolvePolicy reads the detail of the policy arg names, with its body, control ids and version:
// a key, such as KPOL-07, is found through the exact key filter of the policy list; an id is read
// directly. The reads stay out of --json.
func ResolvePolicy(c *client.Client, arg string) (client.CompliancePolicy, error) {
	return policies(c).resolve(arg)
}

// PolicyFilter is what policy list narrows the register to; an empty field filters nothing.
// Control is a control key, id or name, resolved exactly to the id the API filters by. ReviewDue
// keeps the policies whose next review is due today or earlier.
type PolicyFilter struct {
	Search, Key, Owner, Control string
	ReviewDue                   bool
	SortBy, SortDir             string
}

// Check refuses a malformed filter before any call.
func (f PolicyFilter) Check() error {
	_, err := f.query()
	return err
}

func (f PolicyFilter) query() (client.ComplianceListQuery, error) {
	q := client.ComplianceListQuery{Filters: map[string]string{}}
	if err := searchFilter(q.Filters, f.Search); err != nil {
		return q, err
	}
	key, err := ParseKey(f.Key)
	if err != nil {
		return q, err
	}
	q.Filters["key"] = key
	owner := strings.TrimSpace(f.Owner)
	if err := checkLength("--owner", owner, maxOwnerRoleLength); err != nil {
		return q, err
	}
	q.Filters["ownerRole"] = owner
	if f.ReviewDue {
		q.Filters["reviewDue"] = strconv.FormatBool(true)
	}
	q.SortBy, q.SortDirection, err = ParseSort(f.SortBy, f.SortDir, PolicySortFields)
	return q, err
}

// Query checks the filter and returns the API's query for it, with the control resolved to its id.
func (f PolicyFilter) Query(c *client.Client) (client.ComplianceListQuery, error) {
	q, err := f.query()
	if err != nil {
		return q, err
	}
	if strings.TrimSpace(f.Control) != "" {
		ch, err := ResolveControl(c, f.Control)
		if err != nil {
			return q, err
		}
		q.Filters["controlId"] = ch.ID
	}
	return q, nil
}

// ListPolicies reads the policies that match q.
func ListPolicies(c *client.Client, q client.ComplianceListQuery) ([]client.CompliancePolicy, error) {
	return c.ListCompliancePolicies(q)
}

// PrintPolicies writes the policies as a table, or "No policies found." when there are none.
func PrintPolicies(out io.Writer, list []client.CompliancePolicy) error {
	if len(list) == 0 {
		_, _ = fmt.Fprintln(out, "No policies found.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KEY\tNEXT REVIEW\tLAST REVIEW\tINTERVAL\tOWNER\tTITLE")
	for _, p := range list {
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\t%s\t%s\n", guardrail.OneLine(p.Key), guardrail.OneLine(p.NextReviewOn),
			guardrail.OneLine(p.LastReviewedOn), months(p.ReviewIntervalMonths), guardrail.OneLine(p.OwnerRole),
			guardrail.OneLine(p.Title))
	}
	return w.Flush()
}

// PrintPolicy writes every field of one policy, its controls and its text.
func PrintPolicy(out io.Writer, p client.CompliancePolicy) {
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-13s %s\n", label, value)
	}
	line("Key:", guardrail.OneLine(p.Key))
	line("Title:", guardrail.OneLine(p.Title))
	line("ID:", p.ID)
	line("Owner:", guardrail.OneLine(p.OwnerRole))
	line("Review:", "every "+months(p.ReviewIntervalMonths))
	line("Last review:", guardrail.OneLine(p.LastReviewedOn))
	line("Next review:", guardrail.OneLine(p.NextReviewOn))
	if len(p.Controls) == 0 {
		line("Controls:", "-")
	} else {
		line("Controls:", "")
		for _, ct := range p.Controls {
			_, _ = fmt.Fprintf(out, "  %s  %s  %s\n", guardrail.OneLine(ct.Key), guardrail.OneLine(ct.Outcome),
				guardrail.OneLine(ct.Name))
		}
	}
	if p.UpdatedAt != "" {
		line("Updated:", dates.FormatInstant(p.UpdatedAt))
	}
	if p.Body != "" {
		_, _ = fmt.Fprintf(out, "\n%s\n", guardrail.Sanitize(p.Body))
	}
}

// months is a review interval as text, such as "12 months".
func months(n int) string {
	if n == 1 {
		return "1 month"
	}
	return strconv.Itoa(n) + " months"
}

// DeletePolicy deletes policy p, found with ResolvePolicy.
func DeletePolicy(c *client.Client, p client.CompliancePolicy) error {
	return c.DeleteCompliancePolicy(p.ID)
}
