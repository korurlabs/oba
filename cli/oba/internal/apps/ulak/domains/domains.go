// Package domains reads and changes the e-mail rule of the current organization: the domains
// its members' e-mail addresses must be on, and how guests are treated.
package domains

import (
	"fmt"
	"io"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// Get reads the e-mail rule of the client's organization.
func Get(c *client.Client) (client.EmailPolicy, error) {
	return c.GetEmailPolicy()
}

// Print writes the rule as an ALLOWED DOMAINS, GUEST POLICY table. Both values come from the API,
// so they pass through guardrail.OneLine.
func Print(out io.Writer, policy client.EmailPolicy) error {
	domains := "any domain"
	if len(policy.AllowedDomains) > 0 {
		lines := make([]string, 0, len(policy.AllowedDomains))
		for _, domain := range policy.AllowedDomains {
			lines = append(lines, guardrail.OneLine(domain))
		}
		domains = strings.Join(lines, ", ")
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintf(w, "ALLOWED DOMAINS\t%s\n", domains)
	_, _ = fmt.Fprintf(w, "GUEST POLICY\t%s\n", guardrail.OneLine(policy.GuestPolicy))
	return w.Flush()
}
