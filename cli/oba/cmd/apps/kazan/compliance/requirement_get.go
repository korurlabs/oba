package compliance

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newRequirementGetCmd() *cobra.Command {
	var framework string
	cmd := &cobra.Command{
		Use:   "get <code|key|id> [--framework <key>]",
		Short: "Show a requirement with its controls, what it asks and what it means in practice",
		Long: "Shows one requirement: code, title, theme, applicability with its reason for inclusion or the " +
			"justification of its exclusion, status, the linked " +
			"controls with their outcomes, what it asks and what it means in practice (both in Korur's own " +
			"words). A requirement that is not found exits 2.\n\n" +
			"  oba kazan compliance requirement get A.8.13\n" +
			"  oba kazan compliance requirement get A.8.13 --json\n\n" + requirementRefHelp,
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			r, err := compliance.ResolveRequirement(c, args[0], framework)
			if err != nil {
				return err
			}
			// The requirement comes from a list read kept out of --json, so its row is the result.
			if err := jsonresult.Set(r.Raw); err != nil {
				return err
			}
			compliance.PrintRequirement(cmd.OutOrStdout(), r)
			return nil
		},
	}
	cmd.Flags().StringVar(&framework, "framework", "", frameworkFlagHelp)
	return cmd
}
