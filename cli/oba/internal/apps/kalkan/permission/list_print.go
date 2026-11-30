package permission

import (
	"fmt"
	"io"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// PrintList writes the grants as a table: NAME, LEVEL, USER ID.
func PrintList(out io.Writer, grants []client.KalkanPermission) error {
	if len(grants) == 0 {
		_, _ = fmt.Fprintln(out, "No grants. Organization owners still hold MANAGE on every root.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "NAME\tLEVEL\tUSER ID")
	for _, grant := range grants {
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\n", orDash(grant.DisplayName), grant.Level, orDash(grant.UserID))
	}
	return w.Flush()
}

func orDash(s string) string {
	if s == "" {
		return "-"
	}
	return s
}
