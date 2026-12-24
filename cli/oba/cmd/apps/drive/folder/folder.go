// Package folder builds oba drive folder: list, create, rename, move and delete the document
// folders of the organization.
package folder

import (
	"bufio"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

const documentFolderHelp = `A document folder files the organization's documents, as a folder does in SharePoint. Folders
nest without a depth limit; each document sits in one folder or at the root, which is no folder
of its own. A folder's name is unique among its siblings, case ignored.

Folders follow Otak access: the commands need the MEMBER role and access to Otak, and every
member sees and files into every folder.`

// NewCmd builds oba drive folder with its list, create, rename, move and
// delete subcommands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "folder",
		Short: "List, create, rename, move and delete the document folders of the organization",
		Long:  documentFolderHelp,
	}
	cmd.AddCommand(
		newListCmd(),
		newCreateCmd(),
		newRenameCmd(),
		newMoveCmd(),
		newDeleteCmd(),
	)
	return cmd
}

// interactive reports whether the command may ask a question: stdin is a terminal and the output
// is not --json.
func interactive() bool {
	return stdinIsTerminal() && !jsonout.Enabled()
}

// confirm asks question on the terminal and reports whether the answer was yes.
func confirm(cmd *cobra.Command, question string) (bool, error) {
	src := cmd.InOrStdin()
	return terminal.Confirm(bufio.NewReader(src), src, cmd.OutOrStdout(), question)
}
