package compliance

import (
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newControlListCmd() *cobra.Command {
	var filter compliance.ControlFilter
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the controls of the organization",
		Long: "Lists the controls by category, sort order and name, with their keys. The filters combine: --status " +
			"takes a status, --search is the API's search box (part of the key or the name, case ignored, so " +
			"KCTL-2 lists KCTL-20 to KCTL-29 and KCTL-200) and --key lists the one control with exactly that key, " +
			"case ignored, or none.\n\n" +
			"  oba kazan compliance control list --status in-progress\n" +
			"  oba kazan compliance control list --search backup\n" +
			"  oba kazan compliance control list --key KCTL-07 --json",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			query, err := filter.Query()
			if err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			controls, err := compliance.ListControls(c, query)
			if err != nil {
				return err
			}
			return compliance.PrintControls(cmd.OutOrStdout(), controls)
		},
	}
	cmd.Flags().StringVar(&filter.Status, "status", "", "filter by status: "+strings.Join(compliance.Statuses, ", "))
	cmd.Flags().StringVar(&filter.Search, "search", "", "list the controls whose key or name contains this text, case ignored")
	cmd.Flags().StringVar(&filter.Key, "key", "", "list the control with exactly this key, such as KCTL-07, case ignored")
	return cmd
}
