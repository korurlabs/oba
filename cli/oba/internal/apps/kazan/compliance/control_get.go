package compliance

import (
	"fmt"
	"io"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// PrintControl writes one control as labelled lines; the description only when it has one. The
// version is the one an update of the control must send.
func PrintControl(out io.Writer, ch client.ComplianceControl) {
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-12s %s\n", label, value)
	}
	line("Key:", orDash(&ch.Key))
	line("Name:", guardrail.OneLine(ch.Name))
	line("ID:", ch.ID)
	line("Category:", orDash(ch.Category))
	line("Weight:", fmt.Sprint(ch.Weight))
	line("Outcome:", guardrail.OneLine(ch.Outcome))
	line("Status:", guardrail.OneLine(ch.Status))
	line("Expected:", guardrail.OneLine(ch.Expected))
	line("Version:", fmt.Sprint(ch.Version))
	if ch.Description != nil && *ch.Description != "" {
		line("Description:", guardrail.OneLine(*ch.Description))
	}
	if ch.UpdatedAt != "" {
		line("Updated:", dates.FormatInstant(ch.UpdatedAt))
	}
}
