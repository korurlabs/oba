package shrine

import (
	"errors"
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/shrine/document"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const documentImportHelp = `Copies the tree under a local directory into the document library, into --folder (default the
root): every directory becomes the folder of that name under its parent, reused when one exists
(names compared with case ignored), and every file becomes a document of kind FILE titled after
the file. A file is skipped when its folder already holds a document with that title, so a
second run uploads only what is new. Hidden files and directories are copied; only the files an
operating system leaves for itself (.DS_Store, Thumbs.db, desktop.ini) are left out. A symbolic
link is refused, never followed: it is reported as a failed path.

A path that fails is reported and the run goes on. It ends with the number of folders created
and files uploaded, skipped and failed, the failed paths, and a non-zero exit code when any
failed. --dry-run creates and uploads nothing and prints what it would do. With --json the
result is every folder created and document uploaded.

  oba document import ./Sensey --folder <folderId> --dry-run`

func newDocumentImportCmd() *cobra.Command {
	var folder string
	var dryRun bool
	cmd := &cobra.Command{
		Use:   "import <dir>",
		Short: "Copy a local directory tree into the document library",
		Long:  documentImportHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			if _, err := document.ParseFolder(folder); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			jsonout.CollectWrites()
			jsonout.KeepOnFailure()
			result, err := document.Import(c, args[0], folder, dryRun, cmd.OutOrStdout())
			if errors.Is(err, client.ErrSessionExpired) {
				document.PrintSummary(cmd.OutOrStdout(), result, dryRun)
			}
			if err != nil {
				return err
			}
			document.PrintSummary(cmd.OutOrStdout(), result, dryRun)
			if len(result.Failed) > 0 {
				return fmt.Errorf("%d of the paths failed", len(result.Failed))
			}
			return nil
		},
	}
	cmd.Flags().StringVar(&folder, "folder", "", "the folder ID to import into, or root (default the root)")
	cmd.Flags().BoolVar(&dryRun, "dry-run", false, "print what would be created and uploaded, and change nothing")
	return cmd
}
