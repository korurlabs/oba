package shrine

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/shrine/documentfolder"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const documentFolderRenameHelp = `Renames a folder, named by its ID; its parent and its contents stay. The new name follows the
rules of 'oba document folder create'. Keeping the name or changing only its case is allowed.

  oba document folder rename <folderId> Contracts`

func newDocumentFolderRenameCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "rename <folderId> <name>",
		Short: "Rename a document folder",
		Long:  documentFolderRenameHelp,
		Args:  cobra.ExactArgs(2),
		RunE: func(cmd *cobra.Command, args []string) error {
			id, err := documentfolder.ParseID(args[0])
			if err != nil {
				return err
			}
			if _, err := documentfolder.CheckName(args[1]); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			renamed, err := documentfolder.Rename(c, id, args[1])
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Renamed document folder %s\n", documentfolder.Label(renamed))
			return nil
		},
	}
}
