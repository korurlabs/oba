package drive

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/drive/document"
	"github.com/korurlabs/oba-cli/internal/apps/drive/folder"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const documentMoveHelp = `Files a document in the folder that --folder names by its ID ('oba drive folder list'), or
at the root with --folder root. A document sits in one folder at a time. It needs the right to
change the document's relation.

  oba drive move <documentId> --folder <folderId>
  oba drive move <documentId> --folder root`

func newMoveCmd() *cobra.Command {
	var target string
	cmd := &cobra.Command{
		Use:   "move <documentId> --folder <folderId|root>",
		Short: "File a document in a folder or at the root",
		Long:  documentMoveHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			id, err := document.ParseID(args[0])
			if err != nil {
				return err
			}
			if _, err := folder.ParseTarget("--folder", target); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			moved, err := folder.MoveDocument(c, id, target)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Moved document %s to %s\n", document.Label(moved),
				folder.Place(moved.FolderID))
			return nil
		},
	}
	cmd.Flags().StringVar(&target, "folder", "", "ID of the folder to file it in, or root (required)")
	return cmd
}
