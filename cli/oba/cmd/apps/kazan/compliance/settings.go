package compliance

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newSettingsCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "settings",
		Short: "Show the compliance settings of the organization: the prefix of new control keys",
		Long: "Shows the compliance settings of the current organization: the prefix the API puts before the " +
			"number of a new control's key, such as KCTL in KCTL-07. An organization that never set one has KCTL. " +
			"Every member may read the settings; 'settings set' changes them.\n\n" +
			"  oba kazan compliance settings\n" +
			"  oba kazan compliance settings --json",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			settings, err := compliance.GetSettings(c)
			if err != nil {
				return err
			}
			compliance.PrintSettings(cmd.OutOrStdout(), settings)
			return nil
		},
	}
	cmd.AddCommand(newSettingsSetCmd())
	return cmd
}

func newSettingsSetCmd() *cobra.Command {
	var prefix string
	cmd := &cobra.Command{
		Use:   "set --prefix <P>",
		Short: "Set the prefix of new control keys",
		Long: "Sets the prefix of the keys of new controls. Existing controls keep their keys, and the number keeps " +
			"counting across prefixes, so a number is never handed out twice. The prefix is 2 to 10 upper-case " +
			"letters and digits, starting with a letter; it is checked before any call, as the API checks it, and " +
			"sent as given. Only an owner or admin may change it.\n\n" +
			"  oba kazan compliance settings set --prefix KCTL",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			if _, err := compliance.ParsePrefix(prefix); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			settings, err := compliance.SetPrefix(c, prefix)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintln(cmd.OutOrStdout(), "Updated the compliance settings.")
			compliance.PrintSettings(cmd.OutOrStdout(), settings)
			return nil
		},
	}
	cmd.Flags().StringVar(&prefix, "prefix", "", "prefix of new control keys, such as KCTL (required)")
	return cmd
}
