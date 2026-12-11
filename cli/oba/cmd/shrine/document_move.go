package shrine

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/shrine/document"
	"github.com/korurlabs/oba-cli/internal/shrine/documentfolder"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const documentMoveHelp = `Files a document in the folder that --folder names by its ID ('oba document folder list'), or
at the root with --folder root. A document sits in one folder at a time. It needs the right to
change the document's relation.

  oba document move <documentId> --folder <folderId>
  oba document move <documentId> --folder root`

func newDocumentMoveCmd() *cobra.Command {
	var folder string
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
			if _, err := documentfolder.ParseTarget("--folder", folder); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			moved, err := documentfolder.MoveDocument(c, id, folder)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Moved document %s to %s\n", document.Label(moved),
				documentfolder.Place(moved.FolderID))
			return nil
		},
	}
	cmd.Flags().StringVar(&folder, "folder", "", "ID of the folder to file it in, or root (required)")
	return cmd
}
