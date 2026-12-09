// Package backup builds the oba kazan backup commands, which read the backup sources of the
// organization and the compliance asset each one follows.
package backup

import (
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/backup"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

// NewCmd builds the oba kazan backup command with its subcommands. Backup sources belong to the
// organization, so no subcommand reads --board.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "backup",
		Short: "Read the backup sources of the organization",
		Long: "Kazan checks the backups of the organization's Azure PostgreSQL servers and storage accounts. " +
			"Each backup source follows the compliance asset of its resource, which discovery finds from the " +
			"Azure resource id. Backup sources belong to the organization, not to a board, so --board does not " +
			"apply; --org selects another organization. Every member may read them.",
	}
	cmd.AddCommand(newSourceCmd())
	return cmd
}

func newSourceCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "source",
		Short: "List and read the backup sources with the asset each one follows",
		Long: "A backup source is one PostgreSQL server or storage account whose backups Kazan checks: its " +
			"system, its status and the reason for it, its vault and protection settings, and the compliance " +
			"asset it follows. A source is named by its id, as 'source list' prints it.",
	}
	cmd.AddCommand(newSourceListCmd(), newSourceGetCmd())
	return cmd
}

func newSourceListCmd() *cobra.Command {
	var q backup.SourceQuery
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the backup sources with their assets",
		Long: "Lists every backup source of the organization by name, one row per source: its name, system " +
			"and status, then the asset it follows (its key, or (find) with its name for a discovered asset " +
			"that has no key yet), the asset's resource type, status and discovery status, and the source id. " +
			"A source that follows no asset shows " + backup.NoAsset + "; an asset the organization no longer " +
			"has shows NOT FOUND as its status. The API sends the whole list at once, so there are no pages. " +
			"--search matches part of the name or the resource name, case ignored; --status takes " +
			strings.Join(backup.SourceStatuses, ", ") + "; --system takes " + strings.Join(backup.Systems, ", ") +
			"; both are read with case ignored and - for _. --no-asset keeps the sources without an asset. " +
			"With --json the list is printed as the API sent it.\n\n" +
			"  oba kazan backup source list\n" +
			"  oba kazan backup source list --no-asset\n" +
			"  oba kazan backup source list --status failing --json",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			if err := q.Check(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			rows, err := backup.ListSources(c, q)
			if err != nil {
				return err
			}
			return backup.PrintSources(cmd.OutOrStdout(), rows)
		},
	}
	f := cmd.Flags()
	f.StringVar(&q.Search, "search", "", "match part of the name or the resource name, case ignored")
	f.StringVar(&q.Status, "status", "", "only this status: "+strings.Join(backup.SourceStatuses, ", "))
	f.StringVar(&q.System, "system", "", "only this system: "+strings.Join(backup.Systems, ", "))
	f.BoolVar(&q.NoAsset, "no-asset", false, "only the sources that follow no compliance asset yet")
	return cmd
}

func newSourceGetCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "get <id>",
		Short: "Show a backup source with its asset",
		Long: "Shows every field of a backup source: its status and the reason for it, the asset it follows " +
			"with the asset's resource type, status and discovery status, where it lives in Azure, its vault and " +
			"protection settings and its containers. The source is named by its id, as 'source list' prints it; " +
			"an id the organization has no source with exits 2. With --json the source is printed as the API " +
			"sent it.\n\n" +
			"  oba kazan backup source get 5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			if err := backup.CheckSourceID(args[0]); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			row, err := backup.GetSource(c, args[0])
			if err != nil {
				return err
			}
			backup.PrintSource(cmd.OutOrStdout(), row)
			return nil
		},
	}
}
