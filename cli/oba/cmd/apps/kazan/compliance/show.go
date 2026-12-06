package compliance

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newShowCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "show",
		Short: "Show the compliance score, its level and its category breakdown",
		Long: "Shows the live compliance score of the organization: the percentage and level, the number of controls " +
			"with a scorable outcome, when it was last calculated and one percentage per category.",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			score, err := compliance.Show(c)
			if err != nil {
				return err
			}
			return compliance.PrintScore(cmd.OutOrStdout(), score)
		},
	}
}
