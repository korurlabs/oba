package fact

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/otak/fact"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

const approveHelp = `Approves exactly the proposed version with this id. Read its full text and source under 'oba otak
fact list' first. An assistant never runs this unless the person named that version id. The API
returns neither the owner nor the proposer, so check those with the person who asked. The end date
is not checked again: a proposal past its end date can be approved, and 'get' still exits 5. Needs
the ADMIN role, and works only for a signed-in person, not in a cloud run.

  oba otak fact approve 8a1d3c5e-2b4f-4e6a-9c7d-1f2e3a4b5c6d`

func newApproveCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "approve <versionId>",
		Short: "Approve a proposed version of a fact; needs the ADMIN role",
		Long:  approveHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			// Connecting with OBA_TOKEN or an organization name reads /users/me, so a malformed id is
			// refused before it. A cloud run is refused by connectPerson, whatever the id.
			if !machine.Cloud() && !userinput.IsID(args[0]) {
				return fmt.Errorf("invalid version ID %q: use the ID that 'oba otak fact list' prints", guardrail.OneLine(args[0]))
			}
			c, err := connectPerson("approving a fact works only for a signed-in person, not in a cloud run; ask a person to run 'oba otak fact approve <versionId>'")
			if err != nil {
				return err
			}
			version, err := fact.Approve(c, args[0])
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Approved fact %s version %d\n", guardrail.OneLine(version.Key), version.VersionNumber)
			fact.PrintVersion(cmd.OutOrStdout(), version)
			return nil
		},
	}
}
