package shrine

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/shrine/documentfolder"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const documentFolderListHelp = `Lists every folder of the organization as a tree: NAME, indented two spaces per level,
DOCUMENTS, the number of documents filed directly in the folder (not in its subfolders), and ID.
Subfolders follow their folder, sorted by name with case ignored.

  oba document folder list`

func newDocumentFolderListCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "list",
		Short: "List the document folders as a tree",
		Long:  documentFolderListHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			folders, err := documentfolder.List(c)
			if err != nil {
				return err
			}
			return documentfolder.PrintList(cmd.OutOrStdout(), folders)
		},
	}
}
