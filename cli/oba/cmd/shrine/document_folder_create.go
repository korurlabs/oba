package shrine

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/shrine/documentfolder"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const documentFolderCreateHelp = `Creates a folder at the root, or under the folder that --parent names by its ID. The name is
trimmed, holds 1 to 100 characters and no / or \, and must be free among the new folder's
siblings, case ignored.

  oba document folder create Legal
  oba document folder create NDA --parent <folderId>`

func newDocumentFolderCreateCmd() *cobra.Command {
	var parent string
	cmd := &cobra.Command{
		Use:   "create <name>",
		Short: "Create a document folder",
		Long:  documentFolderCreateHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			// Both values are checked before the session is read, so a typo costs no call.
			if err := documentfolder.CheckCreate(args[0], parent); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			created, err := documentfolder.Create(c, args[0], parent)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created document folder %s\n", documentfolder.Label(created))
			return nil
		},
	}
	cmd.Flags().StringVar(&parent, "parent", "", "ID of the folder to create it in (the root when not given)")
	return cmd
}
