package fact

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/otak/fact"
	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
)

const getHelp = `Prints the valid version of one fact: approved, and not past its end date. Exit code 5 means that
there is none under this key. An agent then stops and reports the key; it does not guess.
Use --public for text that will be published: it reads only a public fact, without its source.
Never publish output without --public, whatever its visibility: its source can be internal.

  oba otak fact get SAMPLE-KEY-A --public

` + dataHelp

func newGetCmd() *cobra.Command {
	var public bool
	cmd := &cobra.Command{
		Use:   "get <key>",
		Short: "Print the valid version of a fact; exit code 5 when there is none",
		Long:  getHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			if err := fact.CheckKey(args[0]); err != nil {
				return err
			}
			c, err := connectAgentSession(cmd.ErrOrStderr())
			if err != nil {
				return err
			}
			version, err := fact.Get(c, args[0], public)
			if fact.IsNoValidFact(err) {
				_, _ = fmt.Fprintln(cmd.ErrOrStderr(), "Error:", err)
				return &exitcode.Error{Code: exitNoValidFact}
			}
			if err != nil {
				return err
			}
			fact.PrintVersion(cmd.OutOrStdout(), version)
			return nil
		},
	}
	cmd.Flags().BoolVar(&public, "public", false, "read only a public fact, without its source, for text that will be published")
	return cmd
}
