package fact

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/machine"
	"github.com/korurlabs/oba-cli/internal/apps/otak/fact"
)

const listHelp = `Lists the facts with every version in one table, TEXT cut short and ID the version id. Below it
stands every open proposal of the listed facts with its full text and source, to read before
'oba otak fact approve'.

A text in this list is not true because it is listed. The list also holds texts that do not count:
  PROPOSED  nobody has approved the text yet
  RETIRED   the text was rejected, replaced or withdrawn
  APPROVED  with an END DATE before today (UTC): the text has ended and no longer counts
Only an APPROVED version that has not ended counts as a fact. There is no status REJECTED or ENDED.

To state a text as true, read it with 'oba otak fact get <key>', never from this list; add --public
when it will be published. This holds for a coding assistant too, which can run with your sign-in.

A filter selects facts, not versions: a fact that matches is listed with all its versions. So even
--status APPROVED can print proposed, retired and ended texts. Filters given together must all
match; --ended together with --ends-within-days matches nothing.

Needs the MEMBER role and access to Otak. A guest is refused, and so is an agent, even one with the
role ADMIN. Works only for a signed-in person, not in a cloud run.

  oba otak fact list --status proposed
  oba otak fact list --ends-within-days 30

` + dataHelp

func newListCmd() *cobra.Command {
	var query fact.ListQuery
	var endsWithinDays int
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the facts with all their versions, also those nobody approved; needs the MEMBER role",
		Long:  listHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			if cmd.Flags().Changed("ends-within-days") {
				query.EndsWithinDays = &endsWithinDays
			}
			// Connecting with OBA_TOKEN or an organization name reads /users/me, so a wrong filter is
			// refused before it. A cloud run is refused by connectPerson, whatever the filters.
			if !machine.Cloud() {
				if err := query.Check(); err != nil {
					return err
				}
			}
			c, err := connectPerson("listing facts works only for a signed-in person, not in a cloud run; read one fact with 'oba otak fact get <key>'")
			if err != nil {
				return err
			}
			facts, err := fact.List(c, query)
			if err != nil {
				return err
			}
			return fact.PrintList(cmd.OutOrStdout(), facts)
		},
	}
	cmd.Flags().StringVar(&query.Status, "status", "", "list only facts with a version in this status: PROPOSED, APPROVED or RETIRED, case ignored; prints all their versions")
	cmd.Flags().IntVar(&endsWithinDays, "ends-within-days", 0, "list only facts whose approved version ends within this many days from today (UTC), 0 to 365; 0 is today")
	cmd.Flags().BoolVar(&query.Ended, "ended", false, "list only facts whose approved version has ended: its end date is before today (UTC)")
	return cmd
}
