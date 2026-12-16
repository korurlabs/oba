package shrine

import (
	"errors"
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/shrine/document"
	"github.com/korurlabs/oba-cli/internal/shrine/documentfolder"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const documentUploadHelp = `With one file, stores it as a new document of kind FILE: any file up to 250 MiB, such as a Word
or Excel file, streamed as it is. --folder files it in that folder (default the root) and
--title names it (default the file name).

With a document ID and an .html file, replaces the HTML and the PDF of that document with the
file and the PDF rendered from it. Its local images are inlined as data URIs and it is rendered
with WeasyPrint before anything is sent. Mails the document was attached to keep the PDF they
got.

  oba document upload "Offerte Fabrikam.docx" --folder <folderId>
  oba document upload <documentId> work/nda-acme.html`

func newDocumentUploadCmd() *cobra.Command {
	var folder, title string
	cmd := &cobra.Command{
		Use:   "upload <file> | <id> <file.html>",
		Short: "Store a file as a new document, or replace the HTML and the PDF of a document",
		Long:  documentUploadHelp,
		Args:  cobra.RangeArgs(1, 2),
		RunE: func(cmd *cobra.Command, args []string) error {
			if len(args) == 1 {
				return uploadDocumentFile(cmd, args[0], folder, title)
			}
			if folder != "" || title != "" {
				return errors.New("--folder and --title apply to a new file only; replacing the HTML of a document takes neither")
			}
			id, err := document.ParseID(args[0])
			if err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			d, err := document.Upload(cmd.Context(), c, id, args[1])
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Uploaded the HTML and its PDF to document %s\n", document.Label(d))
			return nil
		},
	}
	cmd.Flags().StringVar(&folder, "folder", "", "the folder ID to file a new file in, or root (default the root)")
	cmd.Flags().StringVar(&title, "title", "", "the title of a new file (default the file name)")
	return cmd
}

// uploadDocumentFile stores one local file as a new FILE document and prints it.
func uploadDocumentFile(cmd *cobra.Command, path, folder, title string) error {
	if _, err := document.ParseFolder(folder); err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	d, err := document.UploadFile(c, path, folder, title)
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Uploaded %s as document %s in %s\n", path, document.Label(d),
		documentfolder.Place(d.FolderID))
	return nil
}
