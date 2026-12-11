package shrine

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/shrine/documentfolder"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const documentFolderMoveHelp = `Moves a folder, with its subfolders and documents, under the folder that --parent names by its
ID, or to the root with --parent root. A folder can not move into itself or its own subfolders
(DOC_VAL_006), and its name must be free among its new siblings, case ignored (DOC_STA_003).

  oba document folder move <folderId> --parent <folderId>
  oba document folder move <folderId> --parent root`

func newDocumentFolderMoveCmd() *cobra.Command {
	var parent string
	cmd := &cobra.Command{
		Use:   "move <folderId> --parent <folderId|root>",
		Short: "Move a document folder under another folder or to the root",
		Long:  documentFolderMoveHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			id, err := documentfolder.ParseID(args[0])
			if err != nil {
				return err
			}
			if _, err := documentfolder.ParseTarget("--parent", parent); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			moved, err := documentfolder.Move(c, id, parent)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Moved document folder %s to %s\n", documentfolder.Label(moved),
				documentfolder.Place(moved.ParentID))
			return nil
		},
	}
	cmd.Flags().StringVar(&parent, "parent", "", "ID of the new parent folder, or root (required)")
	return cmd
}
