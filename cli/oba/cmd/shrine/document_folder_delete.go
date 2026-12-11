package shrine

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/shrine/documentfolder"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const documentFolderDeleteHelp = `Deletes an empty folder, named by its ID. A folder that still holds a subfolder or a document
is refused (DOC_STA_004): move or delete its contents first. On a terminal it asks first,
unless --yes is given.

  oba document folder delete <folderId> --yes`

func newDocumentFolderDeleteCmd() *cobra.Command {
	var yes bool
	cmd := &cobra.Command{
		Use:   "delete <folderId>",
		Short: "Delete an empty document folder",
		Long:  documentFolderDeleteHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runDocumentFolderDelete(cmd, args[0], yes)
		},
	}
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "delete without asking for confirmation")
	return cmd
}

func runDocumentFolderDelete(cmd *cobra.Command, arg string, yes bool) error {
	id, err := documentfolder.ParseID(arg)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	label := id
	if !yes && interactive() {
		// The folder is read only to name it in the question.
		f, err := documentfolder.Find(c, id)
		if err != nil {
			return err
		}
		label = documentfolder.Label(f)
		confirmed, err := confirm(cmd, fmt.Sprintf("Delete document folder %s?", label))
		if err != nil {
			return err
		}
		if !confirmed {
			_, _ = fmt.Fprintln(out, "Cancelled.")
			return nil
		}
	}
	if err := documentfolder.Delete(c, id); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(out, "Deleted document folder %s\n", label)
	return nil
}
