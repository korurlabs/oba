// Package drive builds the oba drive command: the documents of the organization, their folders
// and the document templates they start from.
package drive

import (
	"bufio"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

const documentHelp = `Korur Drive keeps the documents of the organization. A document of kind HTML is an HTML file
with its PDF that belongs to an Otak relation and is written in the name of one of the
organization's legal entities ('oba legal-entity list'): a proposal, an NDA, a contract. It starts
from a document template ('oba drive template list') or a local .html file. Its PDF is rendered
locally with WeasyPrint on every upload ('brew install weasyprint'), and attaching it to a mail
stores a copy of that PDF on the mail, which later uploads leave as it is. A document of kind FILE
is one stored file of any type, uploaded as it is or imported with a directory tree.

The commands act in the current organization ('oba org use'), or the one --org names. They
need the MEMBER role and access to Otak; attaching to a mail needs the ADMIN role.`

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

// NewCmd builds oba drive with its list, get, create, download, upload, import, move and
// attach-to-mail subcommands and the template and folder groups.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "drive",
		Short: "Korur Drive: list, create, download, upload, import, move and attach the documents of the organization",
		Long:  documentHelp,
	}
	cmd.AddCommand(newDocumentListCmd(), newDocumentGetCmd(), newDocumentCreateCmd(), newDocumentDownloadCmd(),
		newDocumentUploadCmd(), newDocumentImportCmd(), newDocumentMoveCmd(), newDocumentAttachCmd(), newDocumentTemplateCmd(), newDocumentFolderCmd())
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
