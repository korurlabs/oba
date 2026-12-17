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
It also shows the controls the playbook implements and the inventory assets its runbooks act on
(key and name); the assets come from the runbooks, not from the playbook.
The runbooks are a set, listed by runbook number: the agent decides which apply and in what
order, from the incident, the description and each runbook's description and steps, which it
reads with 'oba kazan runbook get'. --json prints the playbook as the API sends it, with its
runbooks, controls, assets and version.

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
// line breaks kept and indented, each runbook with its key, title and id, and its controls and
// assets. Every text from the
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
	controls := make([][2]string, len(p.Controls))
	for i, ct := range p.Controls {
		controls[i] = [2]string{ct.Key, ct.Name}
	}
	links(out, "Controls", controls)
	assets := make([][2]string, len(p.Assets))
	for i, a := range p.Assets {
		assets[i] = [2]string{a.Key, a.Name}
	}
	links(out, "Assets", assets)
}

// links writes the heading with the number of rows, then one "key  name" line per row, or "none".
func links(out io.Writer, heading string, rows [][2]string) {
	if len(rows) == 0 {
		_, _ = fmt.Fprintf(out, "\n%s: none\n", heading)
		return
	}
	_, _ = fmt.Fprintf(out, "\n%s (%d):\n", heading, len(rows))
	for _, row := range rows {
		_, _ = fmt.Fprintf(out, "  %s  %s\n", guardrail.OneLine(row[0]), guardrail.OneLine(row[1]))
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
