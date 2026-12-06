package compliance

import (
	"fmt"
	"os"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const assetRefHelp = "An asset is named by its key, such as BM-03, read through the exact key filter of the asset " +
	"list with case ignored (BM-3 and BM-030 never find BM-03), or by its id. Nothing is matched in part."

func newAssetCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "asset",
		Short: "List, read, create, change, delete and import the assets of the inventory",
		Long: "An asset is something the organization protects: its key (such as BM-03, handed out by the API), " +
			"name, category, owner (a role), location, confidentiality, integrity and availability (LOW, MEDIUM, " +
			"HIGH) and the criticality the API derives as their median, and whether it is ACTIVE or RETIRED. " +
			"Every risk is a scenario on one or more assets.\n\n" + assetRefHelp,
	}
	cmd.AddCommand(newAssetListCmd(), newAssetGetCmd(), newAssetCreateCmd(), newAssetUpdateCmd(),
		newAssetDeleteCmd(), newAssetImportCmd())
	return cmd
}

func newAssetListCmd() *cobra.Command {
	var f compliance.AssetFilter
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the assets",
		Long: "Lists the assets with their C/I/A and criticality. --search matches part of the key or the name, " +
			"case ignored; --key lists the one asset with exactly that key, or none. --sort-by takes " +
			strings.Join(compliance.AssetSortFields, ", ") + "; --sort-dir is ASC or DESC.\n\n" +
			"  oba kazan compliance asset list --status active\n" +
			"  oba kazan compliance asset list --category software --sort-by name\n" +
			"  oba kazan compliance asset list --key BM-03 --json",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			q, err := f.Query()
			if err != nil {
				return err
			}
			c, err := session.OrganizationClient()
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
	fl.StringVar(&f.Key, "key", "", "list the asset with exactly this key, such as BM-03, case ignored")
	fl.StringVar(&f.Category, "category", "", "filter by category: "+strings.Join(compliance.AssetCategories, ", "))
	fl.StringVar(&f.Status, "status", "", "filter by status: "+strings.Join(compliance.AssetStatuses, ", "))
	fl.StringVar(&f.SortBy, "sort-by", "", "sort field: "+strings.Join(compliance.AssetSortFields, ", "))
	fl.StringVar(&f.SortDir, "sort-dir", "", "sort direction: ASC or DESC")
	return cmd
}

func newAssetGetCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "get <key|id>",
		Short: "Show an asset with its risks",
		Long: "Shows every field of an asset and the risks on it. A key no asset has exits 2.\n\n" + assetRefHelp + "\n\n" +
			"  oba kazan compliance asset get BM-03\n" +
			"  oba kazan compliance asset get BM-03 --json",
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

// assetFlags are the field flags of asset create and update.
type assetFlags struct {
	name, category, owner, location, confidentiality, integrity, availability string
	description, descriptionFile, status, retirementReason                    string
}

func (f *assetFlags) register(cmd *cobra.Command, required string) {
	fl := cmd.Flags()
	fl.StringVar(&f.name, "name", "", "asset name"+required)
	fl.StringVar(&f.category, "category", "", "category"+required+": "+strings.Join(compliance.AssetCategories, ", "))
	fl.StringVar(&f.owner, "owner", "", "owning role, such as CISO"+required)
	fl.StringVar(&f.location, "location", "", "where it is, such as Azure West Europe")
	fl.StringVar(&f.confidentiality, "confidentiality", "", "confidentiality"+required+": "+strings.Join(compliance.CIALevels, ", "))
	fl.StringVar(&f.integrity, "integrity", "", "integrity"+required+": "+strings.Join(compliance.CIALevels, ", "))
	fl.StringVar(&f.availability, "availability", "", "availability"+required+": "+strings.Join(compliance.CIALevels, ", "))
	fl.StringVar(&f.description, "description", "", "description (Markdown)")
	fl.StringVar(&f.descriptionFile, "description-file", "", "read the description from this file; - reads stdin")
	fl.StringVar(&f.status, "status", "", "status: "+strings.Join(compliance.AssetStatuses, ", ")+" (default ACTIVE)")
	fl.StringVar(&f.retirementReason, "retirement-reason", "", "why the asset was retired; required with --status retired")
}

func newAssetCreateCmd() *cobra.Command {
	var f assetFlags
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create an asset",
		Long: "Creates an asset; the API hands out its key. --name, --category, --owner and the three C/I/A levels " +
			"are required; enum values are read with case ignored, and - or a space reads as _. Every value is " +
			"checked before any call. Only an owner or admin may create one.\n\n" +
			"  oba kazan compliance asset create --name \"PostgreSQL production database\" --category infrastructure \\\n" +
			"    --owner \"Kalseer Lead Engineer\" --location \"Azure West Europe\" \\\n" +
			"    --confidentiality high --integrity high --availability high",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			description, err := textOrFile(cmd, "description", f.description, "description-file", f.descriptionFile)
			if err != nil {
				return err
			}
			in := compliance.AssetInput{
				Name: f.name, Category: f.category, OwnerRole: f.owner, Location: f.location,
				Confidentiality: f.confidentiality, Integrity: f.integrity, Availability: f.availability,
				Status: f.status, RetirementReason: f.retirementReason,
			}
			if description != nil {
				in.Description = *description
			}
			if _, err := in.Request(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			created, err := compliance.CreateAsset(c, in)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created asset %s\n", compliance.AssetLabel(created))
			return nil
		},
	}
	f.register(cmd, " (required)")
	return cmd
}

func newAssetUpdateCmd() *cobra.Command {
	var f assetFlags
	cmd := &cobra.Command{
		Use:   "update <key|id>",
		Short: "Change the given fields of an asset",
		Long: "Reads the asset, lays the given fields over it and sends every field in one PUT, so the others keep " +
			"their values. --location \"\" and --description \"\" clear them. --status active clears the retirement " +
			"reason.\n\n" + assetRefHelp + "\n\n" +
			"  oba kazan compliance asset update BM-20 --status retired --retirement-reason \"Outline was removed\"\n" +
			"  oba kazan compliance asset update BM-03 --availability medium",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			description, err := textOrFile(cmd, "description", f.description, "description-file", f.descriptionFile)
			if err != nil {
				return err
			}
			u := compliance.AssetUpdate{
				Name: changed(cmd, "name", f.name), Category: changed(cmd, "category", f.category),
				OwnerRole: changed(cmd, "owner", f.owner), Location: changed(cmd, "location", f.location),
				Confidentiality: changed(cmd, "confidentiality", f.confidentiality),
				Integrity:       changed(cmd, "integrity", f.integrity),
				Availability:    changed(cmd, "availability", f.availability),
				Description:     description, Status: changed(cmd, "status", f.status),
				RetirementReason: changed(cmd, "retirement-reason", f.retirementReason),
			}
			if err := u.CheckUpdate(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			updated, err := compliance.UpdateAsset(c, args[0], u)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Updated asset %s\n", compliance.AssetLabel(updated))
			return nil
		},
	}
	f.register(cmd, "")
	return cmd
}

func newAssetDeleteCmd() *cobra.Command {
	var yes bool
	cmd := &cobra.Command{
		Use:   "delete <key|id>",
		Short: "Delete an asset",
		Long: "Deletes an asset for good; its number is never handed out again. " +
			"A retired asset is usually better kept: asset update --status retired. On a " +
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
			ok, err := confirmDelete(cmd, yes, fmt.Sprintf("Delete asset %s?", compliance.AssetLabel(a)))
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
		Long: "Reads a CSV file (RFC 4180, UTF-8) with the header key,name,category,owner_role,location," +
			"confidentiality,integrity,availability,criticality,status,retirement_reason,description, in any order " +
			"(kalkan_id may stand for key and retired_reason for retirement_reason; criticality, location, status, retirement_reason and description may be " +
			"missing), and one asset per line, such as BM-03. Every row is checked first: a malformed or repeated " +
			"key, a missing or invalid value, a RETIRED asset without a reason, or a criticality that is not the " +
			"median of its C/I/A refuses the whole file, with every bad row listed, before any write. criticality " +
			"is checked, never sent.\n\n" +
			"An asset whose key exists is matched exactly and updated when a field differs; a missing one is " +
			"created, in ascending number of the file, and gets the next key the API hands out (numbers are never " +
			"reused, so it may differ from the file's): the plan shows it as \"new (key assigned on create)\" and " +
			"the import reads it from the answer. A new row whose name (trimmed, case ignored) an existing asset " +
			"or an earlier new row already has refuses the file, naming the key to put in it instead, so a " +
			"second run never creates an asset twice. Assets the file does not name are left alone, and a second " +
			"run of a file whose keys all exist changes nothing.\n\n" +
			"The import prints the plan; --dry-run changes nothing. On a terminal it asks first, unless --yes is " +
			"given. With --json it prints the counts and the plan. Import assets before risks.\n\n" +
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
				what:   "asset",
				writes: plan.Writes(),
				print:  func() { compliance.PrintImportPlan(cmd.OutOrStdout(), "asset", plan.Items, nil) },
				report: func(dryRun bool, applied int) any { return plan.Report(dryRun, applied) },
				apply:  func() (int, error) { return compliance.ApplyAssetImport(c, plan) },
			}, dryRun, yes)
		},
	}
	cmd.Flags().BoolVar(&dryRun, "dry-run", false, "print the plan and change nothing")
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "apply without asking for confirmation")
	return cmd
}
