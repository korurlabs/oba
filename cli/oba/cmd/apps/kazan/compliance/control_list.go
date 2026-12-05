package compliance

import (
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newControlListCmd() *cobra.Command {
	var status string
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the controls of the organization",
		Long:  "Lists the controls by category, sort order and name.\n\n  oba kazan compliance control list --status in-progress",
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			if strings.TrimSpace(status) != "" {
				if _, err := compliance.ParseStatus(status); err != nil {
					return err
				}
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			controls, err := compliance.ListControls(c, status)
			if err != nil {
				return err
			}
			return compliance.PrintControls(cmd.OutOrStdout(), controls)
		},
	}
	cmd.Flags().StringVar(&status, "status", "", "filter by status: "+strings.Join(compliance.Statuses, ", "))
	return cmd
}
