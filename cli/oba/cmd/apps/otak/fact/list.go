package fact

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/otak/fact"
)

const listHelp = `Lists every version of every fact in one table, TEXT cut short and ID the version id. Below it
stands every open proposal with its full text and source, to read before 'oba otak fact approve'.
An APPROVED version whose end date has passed has ended. Needs the ADMIN role, and works only for
a signed-in person, not in a cloud run.

  oba otak fact list

` + dataHelp

func newListCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "list",
		Short: "List every version of every fact; needs the ADMIN role",
		Long:  listHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			c, err := connectPerson("listing facts works only for a signed-in person, not in a cloud run; read one fact with 'oba otak fact get <key>'")
			if err != nil {
				return err
			}
			facts, err := c.ListFacts()
			if err != nil {
				return err
			}
			return fact.PrintList(cmd.OutOrStdout(), facts)
		},
	}
}
