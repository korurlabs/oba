// Package ulak builds the oba ulak command and adds the commands of each Ulak domain, one
// package per domain under cmd/apps/ulak.
package ulak

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/apps/ulak/domains"
	"github.com/korurlabs/oba-cli/cmd/apps/ulak/invite"
	"github.com/korurlabs/oba-cli/cmd/apps/ulak/member"
	"github.com/korurlabs/oba-cli/cmd/apps/ulak/org"
	"github.com/korurlabs/oba-cli/cmd/apps/ulak/settings"
)

// NewCmd builds the oba ulak command with its subcommands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "ulak",
		Short: "Ulak: create organizations, manage who belongs to them, set key prefixes and e-mail domains",
		Long: "Ulak creates Oba organizations and manages their members and invitations. " +
			"'oba ulak settings' reads and sets the organization's key prefixes, and " +
			"'oba ulak domains' the e-mail domains its members and guests need. " +
			"Every rule on who may do what is the API's, checked against your role in the organization.",
	}
	cmd.AddCommand(org.NewCmd(), member.NewCmd(), invite.NewCmd(), settings.NewCmd(), domains.NewCmd())
	return cmd
}
