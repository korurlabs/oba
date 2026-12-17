package runbook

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

const getHelp = `Shows a runbook, the controls it implements and the assets it acts on (key and name), and every
step in full: its title, id, instructions, shell command and expected outcome, nothing shortened,
so that the agent working a drill ticket reads its steps here. --json prints the runbook as the
API sends it, with its controls, assets, steps and version.

  oba kazan runbook get KRBK-01

` + keyHelp

func newGetCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "get <key>",
		Short: "Show a runbook with all its steps",
		Long:  getHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			if _, err := client.ParseRunbookKey(args[0]); err != nil {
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
			p, err := c.GetRunbook(row.ID)
			if err != nil {
				return err
			}
			printRunbook(cmd.OutOrStdout(), p)
			return nil
		},
	}
}

// printRunbook writes the runbook as labelled lines, then its description and each step in
// full. Texts of several lines keep their line breaks and are indented under their label; every
// text from the API is made terminal-safe first.
func printRunbook(out io.Writer, p client.Runbook) {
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
	if p.Description != nil && strings.TrimSpace(*p.Description) != "" {
		_, _ = fmt.Fprintf(out, "\nDescription:\n%s\n", indent(*p.Description, "  "))
	}
	_, _ = fmt.Fprintf(out, "\nSteps (%d):\n", len(p.Steps))
	for i, s := range p.Steps {
		_, _ = fmt.Fprintf(out, "\n%d. %s\n", i+1, guardrail.OneLine(s.Title))
		if s.ID != "" {
			_, _ = fmt.Fprintf(out, "   ID: %s\n", guardrail.OneLine(s.ID))
		}
		block(out, "Instructions:", s.Instructions)
		if s.Command != nil {
			block(out, "Command:", *s.Command)
		}
		block(out, "Expected outcome:", s.ExpectedOutcome)
	}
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

// block writes label under a step and value below it, indented, with its line breaks kept.
func block(out io.Writer, label, value string) {
	_, _ = fmt.Fprintf(out, "   %s\n%s\n", label, indent(value, "     "))
}

// indent makes value terminal-safe and puts prefix before each of its lines.
func indent(value, prefix string) string {
	lines := strings.Split(guardrail.Sanitize(value), "\n")
	for i, l := range lines {
		lines[i] = prefix + l
	}
	return strings.Join(lines, "\n")
}

// editorName is the name of the member who last saved the runbook, empty when unknown.
func editorName(p client.Runbook) string {
	first, last := "", ""
	if p.UpdatedByFirstName != nil {
		first = *p.UpdatedByFirstName
	}
	if p.UpdatedByLastName != nil {
		last = *p.UpdatedByLastName
	}
	return guardrail.PersonName(first, last, "")
}
