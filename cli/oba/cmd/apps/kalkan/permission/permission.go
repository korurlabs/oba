// Package permission builds oba kalkan permission: list, grant and revoke the levels members hold
// on a Kalkan root page.
package permission

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

const permissionHelp = `Lists, grants and revokes the levels members hold on a Kalkan root page. A level on a root
reaches every page below it: view reads, edit also writes pages, manage also changes these grants.
Every subcommand needs the MANAGE level on the root. An organization owner holds MANAGE on every
root without a grant, and whoever creates a root is granted MANAGE on it. A guest holds at most
view.

<root> is the slug of a root page, such as isms; a path below a root is refused.`

const (
	userFlagHelp  = "email or user ID of the member (required)"
	levelFlagHelp = "level on the root and every page below it: view, edit or manage (required)"
)

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

// NewCmd builds oba kalkan permission with its subcommands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "permission",
		Short: "List, grant and revoke the levels members hold on a Kalkan root page",
		Long:  permissionHelp,
	}
	cmd.AddCommand(newListCmd(), newGrantCmd(), newRevokeCmd())
	return cmd
}
