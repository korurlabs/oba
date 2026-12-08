package compliance

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newControlGetCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "get <KEY|id|name>",
		Short: "Show a control by its key, id or name",
		Long: "Shows a control with its key, expected result, description, version and requirement ids. A key that no control has exits 2; " +
			"more than one control with the key is refused as ambiguous.\n\n" + controlRefHelp + "\n\n" +
			"  oba kazan compliance control get KCTL-07\n" +
			"  oba kazan compliance control get KCTL-07 --json",
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			ch, err := compliance.ResolveControlDetail(c, controlArg(args))
			if err != nil {
				return err
			}
			// The reads that find the control stay out of --json, so its detail is the result.
			if err := jsonresult.Set(ch.Raw); err != nil {
				return err
			}
			compliance.PrintControl(cmd.OutOrStdout(), ch)
			return nil
		},
	}
}
