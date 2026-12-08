package compliance

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
)

// confirmWrite asks before a delete or another write on a terminal unless yes; it reports whether to go on, and
// prints "Cancelled." with a null --json result when not.
func confirmWrite(cmd *cobra.Command, yes bool, question string) (bool, error) {
	if yes || !interactive() {
		return true, nil
	}
	confirmed, err := confirm(cmd, question)
	if err != nil {
		return false, err
	}
	if !confirmed {
		// The lookup before the question is not the result of a cancelled run.
		jsonresult.Nothing()
		_, _ = fmt.Fprintln(cmd.OutOrStdout(), "Cancelled.")
	}
	return confirmed, nil
}
