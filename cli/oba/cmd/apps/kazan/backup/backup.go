// Package backup builds the oba kazan backup commands, which read the backup sources of the
// organization and the compliance asset each one follows, and follow an Azure Backup vault.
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
		Short: "Read the backup sources of the organization and follow backup vaults",
		Long: "Kazan checks the backups of the organization's Azure PostgreSQL servers and storage accounts. " +
			"Each backup source follows the compliance asset of its resource, which discovery finds from the " +
			"Azure resource id. Backup sources belong to the organization, not to a board, so --board does not " +
			"apply; --org selects another organization. Every member may read them; only an admin may follow a " +
			"backup vault.",
	}
	cmd.AddCommand(newSourceCmd(), newVaultCmd())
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

func newVaultCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "vault",
		Short: "Follow an Azure Backup vault, which adds a source per storage account it backs up",
		Long: "An Azure Backup vault is where Kazan reads the backups of the storage accounts it protects. " +
			"Following a vault adds one backup source for every storage account it backs up, and the hourly " +
			"check adds the ones it starts protecting later. The vault itself is not a source.",
	}
	cmd.AddCommand(newVaultFollowCmd())
	return cmd
}

func newVaultFollowCmd() *cobra.Command {
	var in backup.FollowInput
	cmd := &cobra.Command{
		Use:   "follow --connection <name|id> --vault-id <resource id>",
		Short: "Follow a backup vault and add a source for every storage account it backs up",
		Long: "Follows an Azure Backup vault through a CONNECTED Azure connection of the organization and adds a " +
			"backup source for every storage account whose blobs it backs up. --connection names the connection " +
			"by its id or its exact name (case ignored when no name matches exactly); a name several connections " +
			"share is refused with their ids, and an unknown one exits 2. --vault-id is the vault's Azure resource " +
			"id, /subscriptions/<id>/resourceGroups/<group>/providers/Microsoft.DataProtection/backupVaults/<name>; " +
			"another shape or type of resource is refused before any call. The command prints the vault, the sources this follow added and the storage accounts that got " +
			"no source because the asset inventory holds no ACTIVE asset for them: run asset discovery, then " +
			"follow the vault again. Following a vault already followed checks it again and adds only what is " +
			"missing. Only organization admins may follow a vault. Oba never changes the vault or a backup. With " +
			"--json the vault is printed as the API sent it.\n\n" +
			"  oba kazan backup vault follow --connection prod-azure \\\n" +
			"    --vault-id /subscriptions/<id>/resourceGroups/prod/providers/Microsoft.DataProtection/backupVaults/prod-backups",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			if err := in.Check(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			result, err := backup.FollowVault(c, in)
			if err != nil {
				return err
			}
			backup.PrintFollow(cmd.OutOrStdout(), result)
			return nil
		},
	}
	f := cmd.Flags()
	f.StringVar(&in.Connection, "connection", "", "the Azure connection to read the vault through: its id or its name")
	f.StringVar(&in.VaultID, "vault-id", "", "the Azure resource id of the backup vault")
	return cmd
}
