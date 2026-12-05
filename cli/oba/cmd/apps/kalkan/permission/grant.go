package permission

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kalkan/permission"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const permissionGrantHelp = `Gives a member a level on a root page, or changes the level the member holds. A member who
already holds the level is left as is and nothing is sent, so a script can run the same grant
again. A changed level is recorded as the old grant revoked and a new one given.

  oba kalkan permission grant teknoloji --user ana@example.com --level view
  oba kalkan permission grant isms --user ana@example.com --level edit`

func newGrantCmd() *cobra.Command {
	var user, level string
	cmd := &cobra.Command{
		Use:   "grant <root>",
		Short: "Give a member a level on a root page, or change it",
		Long:  permissionGrantHelp + "\n\n" + permissionHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runGrant(cmd, args[0], user, level)
		},
	}
	cmd.Flags().StringVar(&user, "user", "", userFlagHelp)
	cmd.Flags().StringVar(&level, "level", "", levelFlagHelp)
	_ = cmd.MarkFlagRequired("user")
	_ = cmd.MarkFlagRequired("level")
	return cmd
}

func runGrant(cmd *cobra.Command, rawRoot, userRef, rawLevel string) error {
	slug, err := permission.RootSlug(rawRoot)
	if err != nil {
		return err
	}
	level, err := permission.ParseLevel(rawLevel)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	root, err := permission.ResolveRoot(c, slug)
	if err != nil {
		return err
	}
	userID, err := permission.ResolveUser(c, userRef)
	if err != nil {
		return err
	}
	result, err := permission.Grant(c, root, userID, level)
	if err != nil {
		return err
	}
	name := result.Grant.DisplayName
	if name == "" {
		name = userRef
	}
	out := cmd.OutOrStdout()
	switch result.Outcome {
	case permission.GrantUnchanged:
		_, _ = fmt.Fprintf(out, "%s already holds %s on %s; nothing changed\n", name, level, slug)
	case permission.GrantChanged:
		_, _ = fmt.Fprintf(out, "Changed %s's level on %s from %s to %s\n", name, slug, result.Previous, level)
	default:
		_, _ = fmt.Fprintf(out, "Granted %s on %s to %s\n", level, slug, name)
	}
	return nil
}
