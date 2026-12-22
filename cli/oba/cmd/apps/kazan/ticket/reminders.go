package ticket

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/ticket"
)

func newRemindersCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "reminders <ticket>",
		Short: "Show the sent and planned expiry reminders of an EXPIRATION ticket",
		Long: "Shows who was reminded of an EXPIRATION ticket's expiry, newest first, and the reminder steps " +
			"still ahead with the people each would go to now, soonest first. Times are in your local zone; " +
			"a step whose due moment has passed reads \"next run\", the next daily run sends it. " +
			"Any other type of ticket is refused. --json prints the API's data.\n\n" + ticketRefHelp,
		Example: "  oba kazan ticket reminders OPS-42\n  oba kazan ticket reminders OPS-42 --json",
		Args:    cobra.MaximumNArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			ref, err := ticketArg(args)
			if err != nil {
				return err
			}
			c, r, err := start(cmd)
			if err != nil {
				return err
			}
			reminders, err := ticket.Reminders(c, r, ref)
			if err != nil {
				return err
			}
			return ticket.PrintReminders(cmd.OutOrStdout(), reminders)
		},
	}
}
