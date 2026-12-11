package shrine

import "github.com/spf13/cobra"

const documentFolderHelp = `A document folder files the organization's documents, as a folder does in SharePoint. Folders
nest without a depth limit; each document sits in one folder or at the root, which is no folder
of its own. A folder's name is unique among its siblings, case ignored.

Folders follow Otak access: the commands need the MEMBER role and access to Otak, and every
member sees and files into every folder.`

// newDocumentFolderCmd builds oba document folder with its list, create, rename, move and
// delete subcommands.
func newDocumentFolderCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "folder",
		Short: "List, create, rename, move and delete the document folders of the organization",
		Long:  documentFolderHelp,
	}
	cmd.AddCommand(
		newDocumentFolderListCmd(),
		newDocumentFolderCreateCmd(),
		newDocumentFolderRenameCmd(),
		newDocumentFolderMoveCmd(),
		newDocumentFolderDeleteCmd(),
	)
	return cmd
}
