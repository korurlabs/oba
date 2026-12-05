package compliance

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newControlGetCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "get <control>",
		Short: "Show a control",
		Long:  "Shows a control with its expected result and description.\n\n" + controlRefHelp,
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			ch, err := compliance.ResolveControl(c, controlArg(args))
			if err != nil {
				return err
			}
			// The control comes from a list read kept out of --json, so its item is the result.
			if err := jsonresult.Set(ch.Raw); err != nil {
				return err
			}
			compliance.PrintControl(cmd.OutOrStdout(), ch)
			return nil
		},
	}
}
