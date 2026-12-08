package compliance

import (
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newControlOutcomeCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "outcome <control> <OUTCOME>",
		Short: "Record the outcome of a control",
		Long: "Records the outcome of a control; the API sets its status from the outcome (TODO: NOT_STARTED, " +
			"NOT_APPLICABLE: NOT_APPLICABLE, any other: DONE) and recalculates the score. The outcome is the " +
			"last argument: " + strings.Join(compliance.Outcomes, ", ") + ".\n\n" +
			"  oba kazan compliance control outcome MFA enforced pass\n\n" + controlRefHelp,
		Args: cobra.MinimumNArgs(2),
		RunE: func(cmd *cobra.Command, args []string) error {
			last := len(args) - 1
			if _, err := compliance.ParseOutcome(args[last]); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			ch, err := compliance.SetOutcome(c, controlArg(args[:last]), args[last])
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Control %s: outcome %s, status %s\n", compliance.Label(ch.Key, ch.Name, ch.ID), ch.Outcome, ch.Status)
			return nil
		},
	}
}
