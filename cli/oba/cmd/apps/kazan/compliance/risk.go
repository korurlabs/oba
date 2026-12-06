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

const riskRefHelp = "A risk is named by its key, such as RSK-07, read through the exact key filter of the risk list " +
	"with case ignored (RSK-7 and RSK-070 never find RSK-07), or by its id. Assets (BM-03) and vulnerabilities " +
	"(KVE-03) are found the same way; requirements by their exact code, such as A.8.13. Nothing is matched in part."

func newRiskCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "risk",
		Short: "List, read, create, change, delete, link and import the risks of the register",
		Long: "A risk is a scenario on one or more assets: its key (such as RSK-07, handed out by the API), title, " +
			"owner (a role), likelihood and impact from 1 to 5, the score (likelihood × impact) and level the API " +
			"derives from them (1-5 LOW, 6-10 MEDIUM, 11-15 HIGH, 16-25 CRITICAL), the treatment option and plan, " +
			"the residual level, the status and the approval. It links to the ISO 27001 requirements it concerns, " +
			"through which the API derives its controls, and to the vulnerabilities that make it more likely.\n\n" +
			riskRefHelp,
	}
	cmd.AddCommand(newRiskListCmd(), newRiskGetCmd(), newRiskCreateCmd(), newRiskUpdateCmd(), newRiskDeleteCmd(),
		newRiskLinkCmd(true), newRiskLinkCmd(false), newRiskImportCmd())
	return cmd
}

func newRiskListCmd() *cobra.Command {
	var f compliance.RiskFilter
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the risks",
		Long: "Lists the risks, by default the highest score first. The filters combine: --search matches part of " +
			"the key or the title; --key the one risk with exactly that key; --owner a role exactly, " +
			"case ignored; --asset, --requirement and --vulnerability the risks linked to that asset, requirement " +
			"or vulnerability, each resolved exactly first. --sort-by takes " +
			strings.Join(compliance.RiskSortFields, ", ") + "; --sort-dir is ASC or DESC. --requirement is a code of --framework.\n\n" +
			"  oba kazan compliance risk list --treatment acceptance\n" +
			"  oba kazan compliance risk list --asset BM-03 --status open\n" +
			"  oba kazan compliance risk list --requirement A.8.13 --sort-by key --sort-dir ASC --json",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			if err := f.Check(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			q, err := f.Query(c)
			if err != nil {
				return err
			}
			list, err := compliance.ListRisks(c, q)
			if err != nil {
				return err
			}
			return compliance.PrintRisks(cmd.OutOrStdout(), list)
		},
	}
	fl := cmd.Flags()
	fl.StringVar(&f.Search, "search", "", "list the risks whose key or title contains this text, case ignored")
	fl.StringVar(&f.Key, "key", "", "list the risk with exactly this key, such as RSK-07, case ignored")
	fl.StringVar(&f.Status, "status", "", "filter by status: "+strings.Join(compliance.RiskStatuses, ", "))
	fl.StringVar(&f.Treatment, "treatment", "", "filter by treatment: "+strings.Join(compliance.RiskTreatments, ", "))
	fl.StringVar(&f.Approval, "approval", "", "filter by approval: "+strings.Join(compliance.RiskApprovals, ", "))
	fl.StringVar(&f.Owner, "owner", "", "filter by owning role, exactly, case ignored")
	fl.StringVar(&f.Asset, "asset", "", "list the risks on this asset, such as BM-03")
	fl.StringVar(&f.Requirement, "requirement", "", "list the risks linked to this requirement, such as A.8.13")
	fl.StringVar(&f.Vulnerability, "vulnerability", "", "list the risks linked to this vulnerability, such as KVE-03")
	fl.StringVar(&f.Framework, "framework", compliance.DefaultFrameworkKey, "key of the framework the --requirement code belongs to")
	fl.StringVar(&f.SortBy, "sort-by", "", "sort field: "+strings.Join(compliance.RiskSortFields, ", "))
	fl.StringVar(&f.SortDir, "sort-dir", "", "sort direction: ASC or DESC")
	return cmd
}

func newRiskGetCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "get <key|id>",
		Short: "Show a risk with its assets, requirements, controls and vulnerabilities",
		Long: "Shows every field of a risk, its assets, its requirement codes, the controls derived from them and " +
			"its vulnerabilities. A key no risk has exits 2.\n\n" + riskRefHelp + "\n\n" +
			"  oba kazan compliance risk get RSK-07\n" +
			"  oba kazan compliance risk get RSK-07 --json",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			r, err := compliance.ResolveRisk(c, args[0])
			if err != nil {
				return err
			}
			// The risk comes from a list read kept out of --json, so its item is the result.
			if err := jsonresult.Set(r.Raw); err != nil {
				return err
			}
			compliance.PrintRisk(cmd.OutOrStdout(), r)
			return nil
		},
	}
}

// riskFlags are the field flags of risk create and update.
type riskFlags struct {
	title, category, owner, treatment, residual, status, approval string
	description, descriptionFile, plan, planFile                  string
	approvedOn, approvedBy, justification                         string
	likelihood, impact                                            int
	assets                                                        []string
}

func (f *riskFlags) register(cmd *cobra.Command, required string) {
	fl := cmd.Flags()
	fl.StringVar(&f.title, "title", "", "risk title"+required)
	fl.StringVar(&f.category, "category", "", "category, free text, such as Access control")
	fl.StringVar(&f.owner, "owner", "", "owning role, such as CISO"+required)
	fl.IntVar(&f.likelihood, "likelihood", 0, "likelihood, 1 to 5"+required)
	fl.IntVar(&f.impact, "impact", 0, "impact, 1 to 5"+required)
	fl.StringVar(&f.treatment, "treatment", "", "treatment option"+required+": "+strings.Join(compliance.RiskTreatments, ", "))
	fl.StringVar(&f.status, "status", "", "status"+required+": "+strings.Join(compliance.RiskStatuses, ", "))
	fl.StringVar(&f.residual, "residual", "", "residual level after treatment: "+strings.Join(compliance.RiskLevels, ", "))
	fl.StringVar(&f.approval, "approval", "", "approval: "+strings.Join(compliance.RiskApprovals, ", ")+
		" (default DRAFT, or APPROVED with --approved-on)")
	fl.StringVar(&f.approvedOn, "approved-on", "", "approval date, YYYY-MM-DD; with --approval approved")
	fl.StringVar(&f.approvedBy, "approved-by", "", "who approved it, such as \"Merthan Tukus (CISO)\"; with --approval approved")
	fl.StringVar(&f.justification, "acceptance-justification", "", "why the risk is accepted; required with --treatment acceptance")
	fl.StringVar(&f.description, "description", "", "description (Markdown)")
	fl.StringVar(&f.descriptionFile, "description-file", "", "read the description from this file; - reads stdin")
	fl.StringVar(&f.plan, "treatment-plan", "", "treatment plan (Markdown)")
	fl.StringVar(&f.planFile, "treatment-plan-file", "", "read the treatment plan from this file; - reads stdin")
	fl.StringSliceVar(&f.assets, "asset", nil, "asset key, such as BM-03; repeat or separate with commas"+required)
}

// approval is the --approval value, APPROVED when only --approved-on is given on create.
func (f *riskFlags) approvalValue(cmd *cobra.Command) string {
	if !cmd.Flags().Changed("approval") && cmd.Flags().Changed("approved-on") {
		return "APPROVED"
	}
	return f.approval
}

func newRiskCreateCmd() *cobra.Command {
	var f riskFlags
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create a risk",
		Long: "Creates a risk; the API hands out its key. --title, --owner, --likelihood, --impact, --treatment, " +
			"--status and at least one --asset are required. An approved risk needs --approved-on and " +
			"--approved-by; --treatment acceptance needs --acceptance-justification. Every value is checked " +
			"before any call, then each asset key is resolved exactly. Link requirements and vulnerabilities " +
			"with risk link. Only an owner or admin may create one.\n\n" +
			"  oba kazan compliance risk create --title \"No single source of truth for infrastructure\" --owner CISO \\\n" +
			"    --likelihood 4 --impact 4 --treatment reduction --status open --asset BM-03 --asset BM-04",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			description, err := textOrFile(cmd, "description", f.description, "description-file", f.descriptionFile)
			if err != nil {
				return err
			}
			plan, err := textOrFile(cmd, "treatment-plan", f.plan, "treatment-plan-file", f.planFile)
			if err != nil {
				return err
			}
			in := compliance.RiskInput{
				Title: f.title, Category: f.category, OwnerRole: f.owner, Likelihood: f.likelihood, Impact: f.impact,
				Treatment: f.treatment, ResidualLevel: f.residual, Status: f.status, Approval: f.approvalValue(cmd),
				ApprovedOn: f.approvedOn, ApprovedBy: f.approvedBy, AcceptanceJustification: f.justification,
				Assets: f.assets,
			}
			if description != nil {
				in.Description = *description
			}
			if plan != nil {
				in.TreatmentPlan = *plan
			}
			if _, err := in.Request(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			created, err := compliance.CreateRisk(c, in)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created risk %s, score %d (%s)\n", compliance.RiskLabel(created),
				created.Score, created.Level)
			return nil
		},
	}
	f.register(cmd, " (required)")
	return cmd
}

func newRiskUpdateCmd() *cobra.Command {
	var f riskFlags
	cmd := &cobra.Command{
		Use:   "update <key|id>",
		Short: "Change the given fields of a risk",
		Long: "Reads the risk, lays the given fields over it and sends every field in one PUT, so the others keep " +
			"their values; the assets too, unless --asset is given, which replaces them. A text flag given as \"\" " +
			"clears the field. --approval draft clears the approval date and approvers. A change of likelihood or " +
			"impact does not reset the approval.\n\n" + riskRefHelp + "\n\n" +
			"  oba kazan compliance risk update RSK-07 --likelihood 2 --residual low\n" +
			"  oba kazan compliance risk update RSK-07 --approval approved --approved-on 2026-11-18 \\\n" +
			"    --approved-by \"Merthan Tukus (CISO) and Berkhan Tukus (CEO)\"",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			description, err := textOrFile(cmd, "description", f.description, "description-file", f.descriptionFile)
			if err != nil {
				return err
			}
			plan, err := textOrFile(cmd, "treatment-plan", f.plan, "treatment-plan-file", f.planFile)
			if err != nil {
				return err
			}
			u := compliance.RiskUpdate{
				Title: changed(cmd, "title", f.title), Category: changed(cmd, "category", f.category),
				Description: description, OwnerRole: changed(cmd, "owner", f.owner),
				Likelihood: changedInt(cmd, "likelihood", f.likelihood), Impact: changedInt(cmd, "impact", f.impact),
				Treatment: changed(cmd, "treatment", f.treatment), TreatmentPlan: plan,
				ResidualLevel: changed(cmd, "residual", f.residual), Status: changed(cmd, "status", f.status),
				Approval: changed(cmd, "approval", f.approval), ApprovedOn: changed(cmd, "approved-on", f.approvedOn),
				ApprovedBy:              changed(cmd, "approved-by", f.approvedBy),
				AcceptanceJustification: changed(cmd, "acceptance-justification", f.justification),
			}
			if cmd.Flags().Changed("asset") {
				u.Assets = append([]string{}, f.assets...)
			}
			if err := u.CheckUpdate(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			updated, err := compliance.UpdateRisk(c, args[0], u)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Updated risk %s, score %d (%s)\n", compliance.RiskLabel(updated),
				updated.Score, updated.Level)
			return nil
		},
	}
	f.register(cmd, "")
	return cmd
}

func newRiskDeleteCmd() *cobra.Command {
	var yes bool
	cmd := &cobra.Command{
		Use:   "delete <key|id>",
		Short: "Delete a risk",
		Long: "Deletes a risk with its links for good; its number is never handed out again. On a terminal it asks " +
			"first, unless --yes is given.\n\n" + riskRefHelp,
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			r, err := compliance.ResolveRisk(c, args[0])
			if err != nil {
				return err
			}
			ok, err := confirmDelete(cmd, yes, fmt.Sprintf("Delete risk %s?", compliance.RiskLabel(r)))
			if err != nil || !ok {
				return err
			}
			if err := compliance.DeleteRisk(c, r); err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Deleted risk %s\n", compliance.RiskLabel(r))
			return nil
		},
	}
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "delete without asking for confirmation")
	return cmd
}

func newRiskLinkCmd(add bool) *cobra.Command {
	var l compliance.RiskLinks
	use, short, verb, example := "link", "Link a risk to assets, requirements or vulnerabilities", "Adds",
		"  oba kazan compliance risk link RSK-07 --asset BM-05 --requirement A.8.13 --vulnerability KVE-03"
	if !add {
		use, short, verb, example = "unlink", "Unlink assets, requirements or vulnerabilities from a risk", "Removes",
			"  oba kazan compliance risk unlink RSK-07 --requirement A.8.13"
	}
	cmd := &cobra.Command{
		Use:   use + " <key|id> [--asset BM-03]... [--requirement A.8.13]... [--vulnerability KVE-03]...",
		Short: short,
		Long: verb + " the named links of a risk and keeps the others. Every key and code is resolved exactly before " +
			"any write; each kind whose links change is written with one call, and a link already there (or " +
			"already absent) changes nothing. Requirements belong to --framework. A risk keeps at least one " +
			"asset, so unlinking its last asset is refused. With --json it prints the risk.\n\n" + riskRefHelp +
			"\n\n" + example,
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			if err := l.Check(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			res, err := compliance.LinkRisk(c, args[0], l, add)
			if err != nil {
				if !res.Changed {
					return err
				}
				// The links written before the failure stay written; the result says which.
				if setErr := jsonresult.SetPartial(res.Risk.Raw); setErr != nil {
					return setErr
				}
				return fmt.Errorf("%w (%s were written before the failure)", err, res.Written())
			}
			if err := jsonresult.Set(res.Risk.Raw); err != nil {
				return err
			}
			out := cmd.OutOrStdout()
			if !res.Changed {
				_, _ = fmt.Fprintf(out, "Nothing to change on risk %s\n", compliance.RiskLabel(res.Risk))
				return nil
			}
			done := "Linked"
			if !add {
				done = "Unlinked"
			}
			_, _ = fmt.Fprintf(out, "%s %s on risk %s\n", done, res.Summary(), compliance.RiskLabel(res.Risk))
			return nil
		},
	}
	fl := cmd.Flags()
	fl.StringSliceVar(&l.Assets, "asset", nil, "asset key, such as BM-03; repeat or separate with commas")
	fl.StringSliceVar(&l.Requirements, "requirement", nil, "requirement code, such as A.8.13; repeat or separate with commas")
	fl.StringSliceVar(&l.Vulnerabilities, "vulnerability", nil, "vulnerability key, such as KVE-03; repeat or separate with commas")
	fl.StringVar(&l.Framework, "framework", compliance.DefaultFrameworkKey, "key of the framework the requirement codes belong to")
	return cmd
}

func newRiskImportCmd() *cobra.Command {
	var framework string
	var dryRun, yes bool
	cmd := &cobra.Command{
		Use:   "import <file.csv>",
		Short: "Create and update risks and their links from a CSV file",
		Long: "Reads a CSV file (RFC 4180, UTF-8, Markdown fields quoted, newlines allowed) with the header " +
			"kalkan_id,title,category,owner_role,likelihood,impact,score,treatment,status,residual_level,approval," +
			"approved_on,approved_by,acceptance_justification,assets,requirements,description,treatment_plan and " +
			"optionally vulnerabilities, in any order, one risk per line. Lists are ;-separated (BM-03;BM-04, " +
			"A.5.9;A.8.9). kalkan_id is R-07 or a key such as RSK-07: R-07 matches the risk with the " +
			"organization's prefix and 07.\n\n" +
			"Every row is checked first: an invalid value, a score that is not likelihood × impact, inconsistent " +
			"approval fields, a risk without an asset, an asset key no asset has, a code that is no requirement of " +
			"--framework or a vulnerability key no vulnerability has refuses the whole file, with every bad row " +
			"listed, before any write. Keys and codes are matched exactly, never in part. score is checked, never " +
			"sent.\n\n" +
			"A risk whose key exists is updated when a field or its assets differ; a missing one is created, in " +
			"ascending number of the file, and gets the next key the API hands out (numbers are never reused, so " +
			"it may differ from the file's): the plan shows it as \"new (key assigned on create)\" and the import " +
			"reads it from the answer. Each risk gets exactly the requirements of its row in the framework, and " +
			"exactly its vulnerabilities when the file has that column. Risks the file does not name are left " +
			"alone. A new row whose title (trimmed, case ignored) an existing risk or an earlier new row already " +
			"has refuses the file, naming the key to put in it instead, so a second run never creates a risk " +
			"twice; a second run of a file whose keys all exist changes nothing. Import the assets first.\n\n" +
			"The import prints the plan; --dry-run changes nothing. On a terminal it asks first, unless --yes is " +
			"given. With --json it prints the counts and the plan.\n\n" +
			"  oba kazan compliance risk import kalkan-risks.csv --dry-run\n" +
			"  oba kazan compliance risk import kalkan-risks.csv --yes",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			rows, err := openImport(args[0], "risk", func(f *os.File) ([]compliance.RiskRow, error) {
				return compliance.ParseRiskFile(f)
			})
			if err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			plan, err := compliance.LoadRiskImport(c, rows, framework)
			if err != nil {
				return err
			}
			return runImport(cmd, importRun{
				what:   "risk",
				writes: plan.Writes(),
				print:  func() { compliance.PrintRiskImportPlan(cmd.OutOrStdout(), plan) },
				report: func(dryRun bool, applied int) any { return plan.Report(dryRun, applied) },
				apply:  func() (int, error) { return compliance.ApplyRiskImport(c, plan) },
			}, dryRun, yes)
		},
	}
	cmd.Flags().StringVar(&framework, "framework", compliance.DefaultFrameworkKey, "key of the framework the requirement codes belong to")
	cmd.Flags().BoolVar(&dryRun, "dry-run", false, "print the plan and change nothing")
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "apply without asking for confirmation")
	return cmd
}
