package settings

import (
	"fmt"
	"io"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// Print writes the prefixes as a KIND, PREFIX table in the API's order. Both columns come from
// the API, so they pass through guardrail.OneLine.
func Print(out io.Writer, prefixes []client.KeyPrefix) error {
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KIND\tPREFIX")
	for _, p := range prefixes {
		_, _ = fmt.Fprintf(w, "%s\t%s\n", guardrail.OneLine(p.Kind), guardrail.OneLine(p.Prefix))
	}
	return w.Flush()
}
