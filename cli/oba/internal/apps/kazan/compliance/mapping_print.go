package compliance

import (
	"fmt"
	"io"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// PrintMappingPlan writes the skipped rows and controls as warnings to errOut and the plan per
// control to out.
func PrintMappingPlan(out, errOut io.Writer, plan MappingPlan) {
	for _, s := range plan.Skipped {
		_, _ = fmt.Fprintf(errOut, "Warning: line %d: %s %s skipped: clauses 4 to 10 are not in the catalogue yet\n",
			s.Line, s.ControlKey, guardrail.OneLine(s.ISOID))
	}
	for _, s := range plan.SkippedControls {
		_, _ = fmt.Fprintf(errOut, "Warning: %s skipped: all its rows are clause ids, so its links are left alone\n",
			guardrail.OneLine(s.ControlKey))
	}
	for _, p := range plan.Controls {
		state := "unchanged"
		if p.Changed() {
			state = "change"
		}
		if p.Unnamed {
			state += " (not in the file, so its links in the framework are removed)"
		}
		_, _ = fmt.Fprintf(out, "%s %q: %s\n", guardrail.OneLine(p.ControlKey), guardrail.OneLine(p.ControlName), state)
		for _, part := range []struct {
			label string
			codes []string
		}{{"add", p.Added}, {"remove", p.Removed}, {"keep", p.Unchanged}} {
			if len(part.codes) > 0 {
				_, _ = fmt.Fprintf(out, "  %-7s %s\n", part.label+":", strings.Join(part.codes, ", "))
			}
		}
	}
	for _, s := range plan.SkippedControls {
		_, _ = fmt.Fprintf(out, "%s %q: skipped (clause ids only, links left alone)\n",
			guardrail.OneLine(s.ControlKey), guardrail.OneLine(s.ControlName))
	}
	n := plan.Counts()
	_, _ = fmt.Fprintf(out, "%d control(s), %d to change: %d link(s) to add, %d to remove, %d unchanged; "+
		"%d control(s) and %d row(s) skipped.\n",
		n.Controls, n.ChangedControls, n.Added, n.Removed, n.Unchanged, n.SkippedControls, n.Skipped)
}
