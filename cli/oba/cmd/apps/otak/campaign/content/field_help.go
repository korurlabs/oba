package content

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/otak/campaign/content"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

// fieldHelp returns a help function that appends the live request fields to the command's help.
// Without the API it prints the usage and the reason, and still succeeds.
func fieldHelp(intro string, markRequired bool) func(*cobra.Command, []string) {
	return func(cmd *cobra.Command, args []string) {
		section := "Fields unavailable: "
		if c, err := session.UserClient(); err != nil {
			section += err.Error() + "."
		} else {
			section = content.FieldSection(c, markRequired)
		}
		cmd.Long = intro + "\n\n" + section
		cmd.Root().HelpFunc()(cmd, args)
	}
}
