package compliance

import (
	"fmt"
	"os"
	"strconv"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const assetRefHelp = "An asset is named by its key, such as KAST-03, read through the exact key filter of the asset " +
	"list with case ignored (KAST-3 and KAST-030 never find KAST-03), or by its id; a find that is not in scope " +
	"has no key yet and is named by its id. Nothing is matched in part."

func newAssetCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "asset",
		Short: "List, read, create, change, delete and import the assets of the inventory",
		Long: "An asset is something the organization protects: its key (such as KAST-03, handed out by the API), " +
			"name, category, owner (a user of the organization, shown with the position set for that user, " +
			"such as CISO), supplier (the Otak supplier that provides it, if any), location, confidentiality, integrity and availability (LOW, MEDIUM, HIGH) and the criticality the API derives as their median, and whether it is ACTIVE or RETIRED. " +
			"Every risk is a scenario on one or more assets.\n\n" +
			"Discovery finds the organization's Azure and GitHub resources and lists each as a NEW asset without " +
			"a key. 'asset review' takes finds in scope (they then get a key), links them to the asset they are " +
			"part of, or ignores them; 'asset sync' runs discovery now and 'asset sources' shows its state.\n\n" + assetRefHelp,
	}
	cmd.AddCommand(newAssetListCmd(), newAssetGetCmd(), newAssetCreateCmd(), newAssetUpdateCmd(),
		newAssetDeleteCmd(), newAssetImportCmd(), newAssetReviewCmd(), newAssetSyncCmd(),
		newAssetSourcesCmd())
	return cmd
}

func newAssetListCmd() *cobra.Command {
	var f compliance.AssetFilter
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the assets",
		Long: "Lists one page of the assets with their C/I/A, criticality, source and review state. --search " +
			"matches part of the key or the name, case ignored; --key lists the one asset with exactly that key, " +
			"or none. --inventory keeps only the inventory: assets made by hand and finds taken in scope. --source, " +
			"--discovery-status and --type narrow the list to discovered assets; --missing keeps the finds the last " +
			"complete sync of their source no longer returned; --part-of lists the finds linked to one asset, named " +
			"exactly by key or id; --external-id finds the asset with exactly that provider id, case ignored. The " +
			"MISSING column marks missing finds, PART OF names the asset a find is linked to, and PARTS counts an " +
			"asset's linked finds with how many are missing. --owner lists the assets owned by that user, by e-mail " +
			"(case ignored) or user id; the OWNER column names the owner. --supplier lists the assets of that Otak " +
			"supplier, by id or exact name (case ignored), and --supplier none the assets without one. --sort-by " +
			"takes " + strings.Join(compliance.AssetSortFields, ", ") + "; --sort-dir is ASC or DESC. --page " +
			"counts from 1 and --amount is at most " + strconv.Itoa(client.ComplianceAssetPageSize) +
			"; with --json the page and its pagination are printed.\n\n" +
			"  oba kazan compliance asset list --inventory --status active\n" +
			"  oba kazan compliance asset list --source azure --discovery-status new\n" +
			"  oba kazan compliance asset list --missing\n" +
			"  oba kazan compliance asset list --part-of KAST-03\n" +
			"  oba kazan compliance asset list --owner ciso@example.com\n" +
			"  oba kazan compliance asset list --category third_party_service --supplier none\n" +
			"  oba kazan compliance asset list --category software --sort-by name --page 2\n" +
			"  oba kazan compliance asset list --key KAST-03 --json",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			q, err := f.Query(c)
			if err != nil {
				return err
			}
			list, err := compliance.ListAssets(c, q)
			if err != nil {
				return err
			}
			return compliance.PrintAssets(cmd.OutOrStdout(), list)
		},
	}
	fl := cmd.Flags()
	fl.StringVar(&f.Search, "search", "", "list the assets whose key or name contains this text, case ignored")
	fl.StringVar(&f.Key, "key", "", "list the asset with exactly this key, such as KAST-03, case ignored")
	fl.StringVar(&f.Category, "category", "", "filter by category: "+strings.Join(compliance.AssetCategories, ", "))
	fl.StringVar(&f.Status, "status", "", "filter by status: "+strings.Join(compliance.AssetStatuses, ", "))
	fl.StringVar(&f.SortBy, "sort-by", "", "sort field: "+strings.Join(compliance.AssetSortFields, ", "))
	fl.StringVar(&f.SortDir, "sort-dir", "", "sort direction: ASC or DESC")
	fl.StringVar(&f.Source, "source", "", "filter by source: "+strings.Join(compliance.AssetSources, ", "))
	fl.StringVar(&f.DiscoveryStatus, "discovery-status", "",
		"filter by review state: "+strings.Join(compliance.AssetDiscoveryStatuses, ", "))
	fl.StringVar(&f.ResourceType, "type", "", "filter by resource type: "+strings.Join(compliance.AssetResourceTypes, ", "))
	fl.BoolVar(&f.Inventory, "inventory", false,
		"list only the inventory: assets made by hand and finds taken in scope")
	fl.BoolVar(&f.Missing, "missing", false,
		"list only the finds the last complete sync of their source no longer returned")
	fl.StringVar(&f.Owner, "owner", "", "list the assets owned by this user, by e-mail or user id")
	fl.StringVar(&f.Supplier, "supplier", "",
		"list the assets of this Otak supplier, by id or exact name, or none for the assets without one")
	fl.StringVar(&f.PartOf, "part-of", "", "list the finds linked to this asset, such as KAST-03, by key or id")
	fl.StringVar(&f.ExternalID, "external-id", "",
		"list the asset with exactly this provider id, such as an Azure resource id, case ignored")
	fl.IntVar(&f.Page, "page", compliance.DefaultAssetPage, "page to show, from 1")
	fl.IntVar(&f.Amount, "amount", compliance.DefaultAssetAmount,
		"assets per page, at most "+strconv.Itoa(client.ComplianceAssetPageSize))
	return cmd
}

func newAssetGetCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "get <key|id>",
		Short: "Show an asset with its risks and controls",
		Long: "Shows every field of an asset, its owner's name and position, its supplier, the risks on it and the controls " +
			"that protect it (set them with 'control update <control> --asset'). A key no asset has exits 2.\n\n" + assetRefHelp + "\n\n" +
			"  oba kazan compliance asset get KAST-03\n" +
			"  oba kazan compliance asset get KAST-03 --json",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			a, err := compliance.ResolveAsset(c, args[0])
			if err != nil {
				return err
			}
			// The asset comes from a list read kept out of --json, so its item is the result.
			if err := jsonresult.Set(a.Raw); err != nil {
				return err
			}
			compliance.PrintAsset(cmd.OutOrStdout(), a)
			return nil
		},
	}
}

const assetCreateHelp = `Creates one asset from one JSON object on stdin and prints the key the API hands out. The keys
are the API's field names and the values go to the API unchanged; a key the API does not know is
refused before anything is sent. Enum values are written as the API names them, such as
INFRASTRUCTURE or HIGH. Without status the asset starts as ACTIVE; a RETIRED asset needs a
retirementReason. Only an organization owner or admin may create one.

An asset needs an owner, a user of the organization. --owner names the user by e-mail (case
ignored) or user id; the user id replaces any ownerId in the object, which otherwise holds the
owner's user id. An e-mail no member has is refused before anything is written.

--supplier names the Otak supplier that provides the asset, such as the vendor of a SaaS
(THIRD_PARTY_SERVICE) asset, by its relation id or its exact name, case ignored; its id replaces
any supplierId in the object. A name no supplier has, or several suppliers have, is refused before
anything is written; pass the id then.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance asset create --owner lead@example.com <<'EOF'
  {"name": "PostgreSQL production database", "category": "INFRASTRUCTURE",
   "location": "Azure West Europe", "confidentiality": "HIGH", "integrity": "HIGH", "availability": "HIGH"}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance asset create --owner lead@example.com < asset.json`

func newAssetCreateCmd() *cobra.Command {
	var owner, supplier string
	cmd := &cobra.Command{
		Use:   "create [--owner <email|user-id>] [--supplier <name|id>]",
		Short: "Create an asset from one JSON object on stdin",
		Long:  assetCreateHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runAssetCreate(cmd, owner, supplier)
		},
	}
	cmd.Flags().StringVar(&owner, "owner", "", "the asset's owner, by e-mail or user id; replaces ownerId")
	cmd.Flags().StringVar(&supplier, "supplier", "", "the asset's Otak supplier, by exact name or id; replaces supplierId")
	cmd.SetHelpFunc(fieldHelp(assetCreateHelp, compliance.AssetCreateFields, true))
	return cmd
}

func runAssetCreate(cmd *cobra.Command, owner, supplier string) error {
	data, obj, err := readCreateObject(cmd)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := compliance.LoadFields(c, compliance.AssetCreateFields)
	if err != nil {
		return err
	}
	created, err := compliance.CreateAsset(c, fields, data, obj, owner, supplier)
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created asset %s\n", compliance.AssetLabel(created))
	return nil
}

const assetUpdateHelp = `Changes only the fields given in one JSON object on stdin; every other field keeps its value.
"version" is required: the asset's version as 'asset get --json' prints it. When someone changed
the asset since that read, nothing is written and the command says so; run get again and redo the
edit. The command reads the asset, lays the keys over its current values and sends every field
back, since the API replaces them all. The owner goes back too unless ownerId (a user id) is given
or --owner names a user by e-mail or user id (with --owner alone, pass only the version). The
supplier goes back too unless supplierId is given or --supplier names one by exact name or id;
--supplier none clears it. null
clears the location, the description and the retirement reason. A status of ACTIVE clears the
retirement reason unless one is given. A key the API does not know is refused before anything is
sent, and when every key already has its value nothing is sent.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance asset update KAST-20 <<'EOF'
  {"version": 2, "status": "RETIRED", "retirementReason": "Outline was removed"}
  EOF

  oba kazan compliance asset update KAST-03 --owner lead@example.com <<'EOF'
  {"version": 3}
  EOF

  oba kazan compliance asset update KAST-11 --supplier "Microsoft" <<'EOF'
  {"version": 4}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance asset update KAST-03 < patch.json

` + assetRefHelp

func newAssetUpdateCmd() *cobra.Command {
	var owner, supplier string
	cmd := &cobra.Command{
		Use:   "update <key|id> [--owner <email|user-id>] [--supplier <name|id|none>]",
		Short: "Change the given fields of an asset from one JSON object on stdin, with its version",
		Long:  assetUpdateHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runAssetUpdate(cmd, args[0], owner, supplier)
		},
	}
	cmd.Flags().StringVar(&owner, "owner", "", "the asset's new owner, by e-mail or user id; replaces ownerId")
	cmd.Flags().StringVar(&supplier, "supplier", "",
		"the asset's new Otak supplier, by exact name or id, or none to clear it; replaces supplierId")
	cmd.SetHelpFunc(fieldHelp(assetUpdateHelp, compliance.AssetUpdateFields, false))
	return cmd
}

func runAssetUpdate(cmd *cobra.Command, arg, owner, supplier string) error {
	given, err := readUpdateObject(cmd, strings.TrimSpace(owner) != "" || strings.TrimSpace(supplier) != "")
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := compliance.LoadFields(c, compliance.AssetUpdateFields)
	if err != nil {
		return err
	}
	result, sent, err := compliance.UpdateAsset(c, fields, arg, given, owner, supplier)
	if err != nil {
		return err
	}
	return printUpdate(cmd, "asset", compliance.AssetLabel(result), sent, result.Raw)
}

func newAssetDeleteCmd() *cobra.Command {
	var yes bool
	cmd := &cobra.Command{
		Use:   "delete <key|id>",
		Short: "Delete an asset",
		Long: "Deletes an asset for good; its number is never handed out again. " +
			"A retired asset is usually better kept: set its status to RETIRED with asset update. On a " +
			"terminal it asks first, unless --yes is given.\n\n" + assetRefHelp,
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			a, err := compliance.ResolveAsset(c, args[0])
			if err != nil {
				return err
			}
			ok, err := confirmWrite(cmd, yes, fmt.Sprintf("Delete asset %s?", compliance.AssetLabel(a)))
			if err != nil || !ok {
				return err
			}
			if err := compliance.DeleteAsset(c, a); err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Deleted asset %s\n", compliance.AssetLabel(a))
			return nil
		},
	}
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "delete without asking for confirmation")
	return cmd
}

func newAssetImportCmd() *cobra.Command {
	var dryRun, yes bool
	cmd := &cobra.Command{
		Use:   "import <file.csv>",
		Short: "Create and update assets from a CSV file",
		Long: "Reads a CSV file (RFC 4180, UTF-8) with the header key,name,category,owner,location," +
			"confidentiality,integrity,availability,criticality,status,retirement_reason,description, in any order " +
			"(kalkan_id may stand for key and retired_reason for retirement_reason; criticality, location, status, " +
			"retirement_reason and description may be missing), and one asset per line. key is the asset's key in " +
			"Kalkan, such as BM-03. owner is the e-mail (case ignored) or the user id of the asset's owner, a " +
			"member of the organization; each distinct owner is resolved once, and a file with an owner_role " +
			"column is refused. Every row is checked first: a malformed or repeated key, a missing or invalid " +
			"value, an owner who is not a member of the organization, a RETIRED asset without a reason, or a " +
			"criticality that is not the median of its C/I/A refuses the whole file, with every bad row listed, before any write. criticality is checked, never sent.\n\n" +
			"Kalkan keys are not kept. A new asset gets the next Kazan key the API hands out, such as KAST-27, and " +
			"its description ends with the line \"Kalkan: BM-03\". A row is the asset whose description has that " +
			"line, updated when a field differs; the plan shows each row as Kalkan key → Kazan key, \"new\" until " +
			"the create answers, and the run then prints the keys it got. A new row whose name (trimmed, case " +
			"ignored) an existing asset without the note or an earlier new row already has refuses the file, so a " +
			"second run never creates an asset twice. Assets the file does not name are left alone, and a second " +
			"run of the same file changes nothing.\n\n" +
			"The import prints the plan; --dry-run changes nothing. On a terminal it asks first, unless --yes is " +
			"given; without a terminal, or with --json, it writes only with --yes. With --json it prints the counts " +
			"and the plan. Import assets before risks.\n\n" +
			"  oba kazan compliance asset import kalkan-assets.csv --dry-run\n" +
			"  oba kazan compliance asset import kalkan-assets.csv --yes",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			rows, err := openImport(args[0], "asset", func(f *os.File) ([]compliance.AssetRow, error) {
				return compliance.ParseAssetFile(f)
			})
			if err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			plan, err := compliance.LoadAssetImport(c, rows)
			if err != nil {
				return err
			}
			return runImport(cmd, importRun{
				what:         "asset",
				writes:       plan.Writes(),
				print:        func() { compliance.PrintImportPlan(cmd.OutOrStdout(), "asset", plan.Items, nil) },
				report:       func(dryRun bool, applied int) any { return plan.Report(dryRun, applied) },
				apply:        func() (int, error) { return compliance.ApplyAssetImport(c, plan) },
				printApplied: func() { compliance.PrintCreatedKeys(cmd.OutOrStdout(), plan.Items) },
			}, dryRun, yes)
		},
	}
	cmd.Flags().BoolVar(&dryRun, "dry-run", false, "print the plan and change nothing")
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "apply without asking for confirmation")
	return cmd
}
