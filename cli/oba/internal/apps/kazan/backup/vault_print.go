package backup

import (
	"fmt"
	"io"

	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// PrintFollow writes the followed vault, the sources this follow added and the storage accounts
// left out because the asset inventory does not hold them, with the step that brings them in.
func PrintFollow(out io.Writer, r FollowResult) {
	v := r.Vault
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-12s %s\n", label, value)
	}
	line("Vault:", cell(v.Name))
	line("ID:", cell(v.ID))
	line("Azure ID:", cell(v.ResourceID))
	line("Connection:", fmt.Sprintf("%s (%s)", cell(r.Connection.Name), r.Connection.ID))

	if len(v.Sources) == 0 {
		_, _ = fmt.Fprintln(out, "\nSources added: none")
	} else {
		_, _ = fmt.Fprintf(out, "\nSources added (%d):\n", len(v.Sources))
		for _, s := range v.Sources {
			_, _ = fmt.Fprintf(out, "  %s  %s\n", s.ID, cell(s.Name))
		}
	}

	if len(v.ResourcesNotInInventory) == 0 {
		return
	}
	_, _ = fmt.Fprintf(out, "\nNot in the asset inventory, no source added (%d):\n", len(v.ResourcesNotInInventory))
	for _, id := range v.ResourcesNotInInventory {
		_, _ = fmt.Fprintf(out, "  %s\n", guardrail.OneLine(id))
	}
	_, _ = fmt.Fprintln(out, "Run asset discovery ('oba kazan compliance asset sync'), then follow the vault again.")
}
