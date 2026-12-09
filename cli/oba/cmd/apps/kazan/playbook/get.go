package playbook

import (
	"fmt"
	"io"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const getHelp = `Shows a playbook, its description in full and every runbook in it with its key, title and id,
so that the agent working an incident or a drill reads here which runbooks the playbook offers.
The runbooks are a set, listed by runbook number: the agent decides which apply and in what
order, from the incident, the description and each runbook's description and steps, which it
reads with 'oba kazan runbook get'. --json prints the playbook as the API sends it, with its
runbooks and its version.

  oba kazan playbook get KPBK-01

` + keyHelp

func newGetCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "get <key>",
		Short: "Show a playbook with its runbooks",
		Long:  getHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			if _, err := client.ParsePlaybookKey(args[0]); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			row, err := resolve(c, args[0])
			if err != nil {
				return err
			}
			p, err := c.GetPlaybook(row.ID)
			if err != nil {
				return err
			}
			printPlaybook(cmd.OutOrStdout(), p)
			return nil
		},
	}
}

// printPlaybook writes the playbook as labelled lines, then its description in full, with its
// line breaks kept and indented, and each runbook with its key, title and id. Every text from the
// API is made terminal-safe first.
func printPlaybook(out io.Writer, p client.Playbook) {
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-12s %s\n", label, value)
	}
	line("Key:", guardrail.OneLine(p.Key))
	line("Title:", guardrail.OneLine(p.Title))
	if editor := editorName(p); editor != "" {
		line("Updated by:", editor)
	}
	if p.CreatedAt != "" {
		line("Created:", dates.FormatInstant(p.CreatedAt))
	}
	if p.UpdatedAt != "" {
		line("Updated:", dates.FormatInstant(p.UpdatedAt))
	}
	line("Version:", fmt.Sprint(p.Version))
	line("ID:", p.ID)
	if p.Description != nil && strings.TrimSpace(*p.Description) != "" {
		_, _ = fmt.Fprintf(out, "\nDescription:\n%s\n", indent(*p.Description, "  "))
	}
	_, _ = fmt.Fprintf(out, "\nRunbooks (%d):\n", len(p.Runbooks))
	for _, r := range p.Runbooks {
		_, _ = fmt.Fprintf(out, "  %s %s\n", guardrail.OneLine(r.RunbookKey), guardrail.OneLine(r.RunbookTitle))
		_, _ = fmt.Fprintf(out, "    Runbook ID: %s\n", guardrail.OneLine(r.RunbookID))
	}
}

// editorName is the name of the member who last saved the playbook, empty when unknown.
func editorName(p client.Playbook) string {
	first, last := "", ""
	if p.UpdatedByFirstName != nil {
		first = *p.UpdatedByFirstName
	}
	if p.UpdatedByLastName != nil {
		last = *p.UpdatedByLastName
	}
	return guardrail.PersonName(first, last, "")
}
