package permission

import (
	"bufio"
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kalkan/permission"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const permissionRevokeHelp = `Takes a member's grant on a root page away, after asking for confirmation; without a terminal
to ask on, pass --yes. Kalkan keeps the revoked grant on record. A member who holds no grant is
reported on stderr and nothing is sent. An organization owner keeps MANAGE, which no grant gives.

  oba kalkan permission revoke teknoloji --user ana@example.com --yes`

func newRevokeCmd() *cobra.Command {
	var user string
	var yes bool
	cmd := &cobra.Command{
		Use:   "revoke <root>",
		Short: "Take a member's grant on a root page away",
		Long:  permissionRevokeHelp + "\n\n" + permissionHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runRevoke(cmd, args[0], user, yes)
		},
	}
	cmd.Flags().StringVar(&user, "user", "", userFlagHelp)
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "revoke without asking for confirmation")
	_ = cmd.MarkFlagRequired("user")
	return cmd
}

func runRevoke(cmd *cobra.Command, rawRoot, userRef string, yes bool) error {
	slug, err := permission.RootSlug(rawRoot)
	if err != nil {
		return err
	}
	if !yes && !stdinIsTerminal() {
		return terminal.ErrRevokeNeedsYes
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
	grants, err := permission.List(c, root)
	if err != nil {
		return err
	}
	grant, held := permission.FindUserGrant(grants, userID)
	if !held {
		_, _ = fmt.Fprintf(cmd.ErrOrStderr(), "%s holds no grant on %s; nothing to revoke\n", userRef, slug)
		return nil
	}
	name := grant.DisplayName
	if name == "" {
		name = userRef
	}
	out := cmd.OutOrStdout()
	if !yes {
		src := cmd.InOrStdin()
		question := fmt.Sprintf("Revoke %s's %s on %s?", name, grant.Level, slug)
		confirmed, err := terminal.Confirm(bufio.NewReader(src), src, out, question)
		if err != nil {
			return err
		}
		if !confirmed {
			// The grants read to find the member's are not the result of a cancelled run.
			jsonresult.Nothing()
			_, _ = fmt.Fprintln(out, "Cancelled.")
			return nil
		}
	}
	if _, err := permission.Revoke(c, root, grants, userID); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(out, "Revoked %s's %s on %s\n", name, grant.Level, slug)
	return nil
}
