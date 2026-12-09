package playbook

import (
	"fmt"
	"io"
	"net/url"
	"strings"
	"text/tabwriter"
	"unicode/utf8"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

// maxSearchLength is the longest search the API accepts.
const maxSearchLength = 255

const listHelp = `Lists every playbook of the organization by key. --search matches the key or the title, partial
and case ignored; it only lists, and never chooses the playbook of a change.
  oba kazan playbook list --search ransomware`

func newListCmd() *cobra.Command {
	var search string
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the playbooks of the organization",
		Long:  listHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			query := url.Values{}
			if s := strings.TrimSpace(search); s != "" {
				if n := utf8.RuneCountInString(s); n > maxSearchLength {
					return fmt.Errorf("--search must be at most %d characters, got %d", maxSearchLength, n)
				}
				query.Set("search", s)
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			playbooks, err := c.ListPlaybooks(query)
			if err != nil {
				return err
			}
			return printList(cmd.OutOrStdout(), playbooks)
		},
	}
	cmd.Flags().StringVar(&search, "search", "", "match the key or the title, case ignored")
	return cmd
}

// printList writes the playbooks as a table, or "No playbooks found." when there are none.
func printList(out io.Writer, playbooks []client.PlaybookListItem) error {
	if len(playbooks) == 0 {
		_, _ = fmt.Fprintln(out, "No playbooks found.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KEY\tTITLE\tRUNBOOKS\tUPDATED")
	for _, p := range playbooks {
		_, _ = fmt.Fprintf(w, "%s\t%s\t%d\t%s\n", guardrail.OneLine(p.Key), guardrail.OneLine(p.Title), p.RunbookCount,
			dates.FormatInstant(p.UpdatedAt))
	}
	return w.Flush()
}
