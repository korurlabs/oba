package compliance

import (
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newControlStatusCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "status <control> <STATUS>",
		Short: "Set the status of the work on a control",
		Long: "Sets the status of a control and changes nothing else; the score does not move. The status is " +
			"the last argument: " + strings.Join(compliance.Statuses, ", ") + ".\n\n" +
			"  oba kazan compliance control status MFA enforced in-progress\n\n" + controlRefHelp,
		Args: cobra.MinimumNArgs(2),
		RunE: func(cmd *cobra.Command, args []string) error {
			last := len(args) - 1
			if _, err := compliance.ParseStatus(args[last]); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			ch, err := compliance.SetStatus(c, controlArg(args[:last]), args[last])
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Control %s: status %s\n", compliance.Label(ch.Key, ch.Name, ch.ID), ch.Status)
			return nil
		},
	}
}
