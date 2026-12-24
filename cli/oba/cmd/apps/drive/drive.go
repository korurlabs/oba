// Package drive builds the oba drive command: the documents of the organization, and the folder
// and template groups, each in its own package under cmd/apps/drive.
package drive

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/apps/drive/folder"
	"github.com/korurlabs/oba-cli/cmd/apps/drive/template"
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

// NewCmd builds oba drive with its list, get, create, download, upload, import, move and
// attach-to-mail subcommands and the template and folder groups.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "drive",
		Short: "Korur Drive: list, create, download, upload, import, move and attach the documents of the organization",
		Long:  documentHelp,
	}
	cmd.AddCommand(newListCmd(), newGetCmd(), newCreateCmd(), newDownloadCmd(),
		newUploadCmd(), newImportCmd(), newMoveCmd(), newAttachCmd(), template.NewCmd(), folder.NewCmd())
	return cmd
}
