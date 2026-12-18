package shrine

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/shrine/document"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const documentDownloadHelp = `Writes a document to --output. A document of kind FILE is written as its stored file, by
default under its original name in the current directory. Any other document is written as its
HTML, by default <title>.html; edit it and send it back with 'oba document upload <id>
<file.html>'. An existing file is not overwritten unless --force is given.

  oba document download <documentId> --output work/nda-acme.html`

func newDocumentDownloadCmd() *cobra.Command {
	var output string
	var force bool
	cmd := &cobra.Command{
		Use:   "download <id>",
		Short: "Write the stored file or the HTML of a document to a file",
		Long:  documentDownloadHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			id, err := document.ParseID(args[0])
			if err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			path, err := document.Download(c, id, output, force)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Wrote %s\n", path)
			return nil
		},
	}
	cmd.Flags().StringVarP(&output, "output", "o", "", "the file to write (default the original file name, or <title>.html)")
	cmd.Flags().BoolVar(&force, "force", false, "overwrite an existing file")
	return cmd
}
