package fact

import (
	"fmt"
	"io"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// PrintVersion writes one version as a block. The text comes last with every line indented, so
// that no line of it can pass for a field of the block.
func PrintVersion(out io.Writer, v client.FactVersion) {
	_, _ = fmt.Fprintf(out, "Key         %s\nVersion     %d (%s)\nStatus      %s\nVisibility  %s\nEnd date    %s (last valid day, UTC)\n",
		cell(v.Key), v.VersionNumber, cell(v.ID), cell(v.Status), cell(v.Visibility), cell(v.EndDate))
	if v.Source != "" {
		_, _ = fmt.Fprintf(out, "Source      %s\n", cell(v.Source))
	}
	_, _ = fmt.Fprintf(out, "Text\n  %s\n", strings.ReplaceAll(guardrail.Sanitize(v.Text), "\n", "\n  "))
}

// PrintList writes every version as a table row, then each proposal as a block, so that an
// approver reads its whole text and source first.
func PrintList(out io.Writer, facts []client.Fact) error {
	if len(facts) == 0 {
		_, _ = fmt.Fprintln(out, "No facts.")
		return nil
	}
	var proposals strings.Builder
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KEY\tVERSION\tSTATUS\tVISIBILITY\tEND DATE\tTEXT\tID")
	for _, f := range facts {
		for _, v := range f.Versions {
			_, _ = fmt.Fprintf(w, "%s\t%d\t%s\t%s\t%s\t%s\t%s\n", cell(v.Key), v.VersionNumber, cell(v.Status),
				cell(v.Visibility), cell(v.EndDate), textCell(v.Text), cell(v.ID))
			if v.Status == "PROPOSED" {
				_, _ = fmt.Fprintln(&proposals)
				PrintVersion(&proposals, v)
			}
		}
	}
	if err := w.Flush(); err != nil || proposals.Len() == 0 {
		return err
	}
	_, err := fmt.Fprint(out, "\nWaiting for approval:\n", proposals.String())
	return err
}

// textCell is the start of text on one line, cut after 40 characters.
func textCell(text string) string {
	runes := []rune(cell(text))
	if len(runes) <= 40 {
		return string(runes)
	}
	return string(runes[:40]) + "..."
}

// cell is value on one line with every terminal control removed, or "-" when nothing is left.
func cell(value string) string {
	if clean := guardrail.OneLine(value); clean != "" {
		return clean
	}
	return "-"
}
