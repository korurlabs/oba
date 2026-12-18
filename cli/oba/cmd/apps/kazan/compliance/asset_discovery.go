package compliance

import (
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const assetReviewHelp = `Reviews discovered assets, all or nothing, with one decision for every asset named:

  --in-scope   the assets join the inventory and each gets the next key; --owner names the user
               who owns them, by e-mail (case ignored) or user id, and --c, --i and --a their
               confidentiality, integrity and availability (LOW, MEDIUM or HIGH), each needed
               unless the asset has it already
  --link KEY   the assets become part of the keyed asset KEY, such as KAST-03
  --ignore R   the assets are left out, with R as the reason
  --new        the assets go back among the finds to review

Each asset goes with the version just read: when someone changed one of them since, nothing is
written and the command says which. Only an owner or admin may review. On a terminal it asks
first, unless --yes is given.

  oba kazan compliance asset list --discovery-status new
  oba kazan compliance asset review <id> <id> --in-scope --owner lead@example.com --c high --i high --a medium
  oba kazan compliance asset review <id> --link KAST-03
  oba kazan compliance asset review <id> --ignore "test subscription" --yes

`

func newAssetReviewCmd() *cobra.Command {
	var r compliance.AssetReview
	var yes bool
	cmd := &cobra.Command{
		Use:   "review <key|id>... (--in-scope | --link KEY | --ignore REASON | --new)",
		Short: "Take discovered assets in scope, link them to an asset, ignore them or put them back to new",
		Long:  assetReviewHelp + assetRefHelp,
		Args:  cobra.MinimumNArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			r.IgnoreGiven = cmd.Flags().Changed("ignore")
			if _, err := r.Check(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			req, found, err := compliance.LoadAssetReview(c, args, r)
			if err != nil {
				return err
			}
			labels := make([]string, len(found))
			for i, a := range found {
				labels[i] = compliance.AssetLabel(a)
			}
			question := fmt.Sprintf("Set %s to %s?", strings.Join(labels, ", "), req.DiscoveryStatus)
			ok, err := confirmWrite(cmd, yes, question)
			if err != nil || !ok {
				return err
			}
			reviewed, err := compliance.ReviewAssets(c, req, found)
			if err != nil {
				return err
			}
			return compliance.PrintReviewedAssets(cmd.OutOrStdout(), reviewed)
		},
	}
	fl := cmd.Flags()
	fl.BoolVar(&r.InScope, "in-scope", false, "take the assets in scope; they get keys")
	fl.StringVar(&r.Owner, "owner", "", "with --in-scope: the user who owns the assets, by e-mail or user id")
	fl.StringVar(&r.Confidentiality, "c", "", "with --in-scope: confidentiality, LOW, MEDIUM or HIGH")
	fl.StringVar(&r.Integrity, "i", "", "with --in-scope: integrity, LOW, MEDIUM or HIGH")
	fl.StringVar(&r.Availability, "a", "", "with --in-scope: availability, LOW, MEDIUM or HIGH")
	fl.StringVar(&r.LinkTo, "link", "", "make the assets part of this keyed asset, such as KAST-03")
	fl.StringVar(&r.Ignore, "ignore", "", "ignore the assets, with this reason")
	fl.BoolVar(&r.New, "new", false, "put the assets back among the finds to review")
	fl.BoolVarP(&yes, "yes", "y", false, "review without asking for confirmation")
	return cmd
}

func newAssetSyncCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "sync",
		Short: "Run asset discovery now",
		Long: "Reads every discovery source of the organization (Azure, GitHub) now and prints one line per " +
			"source: its last run, the new and missing finds, and its error. A source that is running already " +
			"is reported as running. The sync is refused while every source runs, and while every source ran " +
			"less than 5 minutes ago; the message then says how long to wait. Discovery also runs on its own " +
			"schedule. Only an owner or admin may sync.\n\n" +
			"  oba kazan compliance asset sync\n" +
			"  oba kazan compliance asset list --discovery-status new",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			sources, err := compliance.SyncDiscovery(c)
			if err != nil {
				return err
			}
			compliance.PrintDiscoverySources(cmd.OutOrStdout(), sources)
			return nil
		},
	}
}

func newAssetSourcesCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "sources",
		Short: "Show the sync state of each discovery source",
		Long: "Prints one line per discovery source of the organization (Azure, GitHub): its last run, the new " +
			"and missing finds, whether it is running, and the error of its last failed run. Nothing is synced; " +
			"'asset sync' runs discovery now.\n\n" +
			"  oba kazan compliance asset sources",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			sources, err := c.ListComplianceDiscoverySources()
			if err != nil {
				return err
			}
			compliance.PrintDiscoverySources(cmd.OutOrStdout(), sources)
			return nil
		},
	}
}
