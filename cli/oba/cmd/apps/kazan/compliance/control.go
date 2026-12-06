package compliance

import "github.com/spf13/cobra"

func newControlCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "control",
		Short: "List, read, create, change and delete the controls behind the compliance score",
		Long: "A control is one security requirement the compliance score weighs: its key (such as KCTL-07, handed " +
			"out by the API on create and never changed), what is expected, its weight and category, " +
			"the outcome found and the status of the work on it. A control with outcome PASS, PARTIAL, FAIL or " +
			"NO_LICENSE counts toward the score; TODO and NOT_APPLICABLE do not.\n\n" + controlRefHelp,
	}
	cmd.AddCommand(
		newControlListCmd(), newControlGetCmd(), newControlCreateCmd(), newControlUpdateCmd(),
		newControlOutcomeCmd(), newControlStatusCmd(), newControlDeleteCmd(),
	)
	return cmd
}
