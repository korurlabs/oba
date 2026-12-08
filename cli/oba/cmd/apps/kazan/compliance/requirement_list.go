package compliance

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newRequirementListCmd() *cobra.Command {
	var framework, search string
	var applicable bool
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the Statement of Applicability",
		Long: "Lists the requirements with their applicability, derived status (IMPLEMENTED, " +
			"PARTIALLY_IMPLEMENTED, NOT_IMPLEMENTED or NOT_APPLICABLE), linked control keys and justification (the " +
			"reason for inclusion of an applicable requirement, the reason for exclusion of another), by framework key, then " +
			"code. --framework lists one framework, named by its exact key with case ignored. --search matches part of the " +
			"key, code, title or description, case ignored; --applicable lists only the applicable requirements, --applicable=false only the excluded ones.\n\n" +
			"  oba kazan compliance requirement list\n" +
			"  oba kazan compliance requirement list --framework ISO27001:2022\n" +
			"  oba kazan compliance requirement list --search backup\n" +
			"  oba kazan compliance requirement list --applicable=false --json",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			filter := compliance.RequirementFilter{FrameworkKey: framework, Search: search}
			if cmd.Flags().Changed("applicable") {
				filter.Applicable = &applicable
			}
			query, err := filter.Query()
			if err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			requirements, err := compliance.ListRequirements(c, query)
			if err != nil {
				return err
			}
			return compliance.PrintRequirements(cmd.OutOrStdout(), requirements)
		},
	}
	cmd.Flags().StringVar(&framework, "framework", "", "list only the requirements of the framework with exactly this key, such as ISO27001:2022")
	cmd.Flags().StringVar(&search, "search", "", "list the requirements whose key, code, title or description contains this text, case ignored")
	cmd.Flags().BoolVar(&applicable, "applicable", false, "list only applicable requirements; --applicable=false lists only excluded ones")
	return cmd
}
