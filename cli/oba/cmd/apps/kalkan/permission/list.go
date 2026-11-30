package permission

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kalkan/permission"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const permissionListHelp = `Lists the live grants of a root page: NAME, LEVEL, USER ID. Organization owners hold MANAGE
without a grant and are not listed.

  oba kalkan permission list isms`

func newListCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "list <root>",
		Short: "List the grants of a root page",
		Long:  permissionListHelp + "\n\n" + permissionHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runList(cmd, args[0])
		},
	}
}

func runList(cmd *cobra.Command, rawRoot string) error {
	slug, err := permission.RootSlug(rawRoot)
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
	grants, err := permission.List(c, root)
	if err != nil {
		return err
	}
	return permission.PrintList(cmd.OutOrStdout(), grants)
}
