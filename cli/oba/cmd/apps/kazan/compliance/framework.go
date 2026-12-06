package compliance

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newFrameworkCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "framework",
		Short: "List the compliance frameworks and the organization's readiness against them",
		Long: "A framework is a published standard, such as ISO/IEC 27001:2022, whose requirements the controls are " +
			"linked to. The catalogue is read-only.",
	}
	cmd.AddCommand(newFrameworkListCmd())
	return cmd
}

func newFrameworkListCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "list",
		Short: "List the frameworks with the organization's readiness",
		Long: "Lists every framework with the organization's readiness, derived on every read from applicability, " +
			"links and the controls' outcomes: implemented plus half of partially implemented, over the applicable " +
			"requirements. " +
			"READINESS shows \"-\" when no requirement applies.\n\n" +
			"  oba kazan compliance framework list\n" +
			"  oba kazan compliance framework list --json",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			frameworks, err := compliance.ListFrameworks(c)
			if err != nil {
				return err
			}
			return compliance.PrintFrameworks(cmd.OutOrStdout(), frameworks)
		},
	}
}
