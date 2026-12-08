package compliance

import (
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const settingsHelp = "Shows the compliance settings of the current organization: the prefix the API puts before " +
	"the number of a new control, risk, asset, evidence and policy key, such as KCTL in KCTL-07, KRSK in KRSK-07, " +
	"KAST in KAST-03, KEVD in KEVD-03 and KPOL in KPOL-09 (the defaults). Every member may read the settings; 'settings set' changes them.\n\n" +
	"  oba kazan compliance settings get\n" +
	"  oba kazan compliance settings get --json"

func runSettingsGet(cmd *cobra.Command, _ []string) error {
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
}

func newSettingsCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "settings",
		Short: "Show the compliance settings of the organization: the prefixes of new keys",
		Long:  settingsHelp,
		Args:  cobra.NoArgs,
		RunE:  runSettingsGet,
	}
	cmd.AddCommand(&cobra.Command{
		Use:   "get",
		Short: "Show the prefixes of new control, risk, asset, evidence and policy keys",
		Long:  settingsHelp,
		Args:  cobra.NoArgs,
		RunE:  runSettingsGet,
	}, newSettingsSetCmd())
	return cmd
}

func newSettingsSetCmd() *cobra.Command {
	var control, risk, asset, evidence, policy string
	cmd := &cobra.Command{
		Use:   "set [--prefix P] [--risk-key-prefix P] [--asset-key-prefix P] [--evidence-key-prefix P] [--policy-key-prefix P]",
		Short: "Set the prefixes of new control, risk, asset, evidence and policy keys",
		Long: "Sets the prefixes of the keys of new controls, risks, assets, evidence items and policies; the prefixes not " +
			"given keep their values. Existing items keep their keys, and each number keeps counting across " +
			"prefixes, so a number is never handed out twice. A prefix is 2 to 10 upper-case letters and digits, " +
			"starting with a letter; it is checked before any call, as the API checks it, and sent as given. Only " +
			"an owner or admin may change them.\n\n" +
			"  oba kazan compliance settings set --prefix KCTL\n" +
			"  oba kazan compliance settings set --risk-key-prefix RSK --asset-key-prefix BM --evidence-key-prefix BW\n" +
			"  oba kazan compliance settings set --policy-key-prefix POL",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			in := compliance.SettingsInput{
				Control: changed(cmd, "prefix", control), Risk: changed(cmd, "risk-key-prefix", risk),
				Asset: changed(cmd, "asset-key-prefix", asset), Evidence: changed(cmd, "evidence-key-prefix", evidence),
				Policy: changed(cmd, "policy-key-prefix", policy),
			}
			if err := in.Check(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			settings, err := compliance.UpdateSettings(c, in)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintln(cmd.OutOrStdout(), "Updated the compliance settings.")
			compliance.PrintSettings(cmd.OutOrStdout(), settings)
			return nil
		},
	}
	f := cmd.Flags()
	f.StringVar(&control, "prefix", "", "prefix of new control keys, such as KCTL")
	f.StringVar(&risk, "risk-key-prefix", "", "prefix of new risk keys, such as RSK")
	f.StringVar(&asset, "asset-key-prefix", "", "prefix of new asset keys, such as BM")
	f.StringVar(&evidence, "evidence-key-prefix", "", "prefix of new evidence keys, such as BW")
	f.StringVar(&policy, "policy-key-prefix", "", "prefix of new policy keys, such as POL")
	return cmd
}
