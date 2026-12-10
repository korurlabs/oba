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

const riskRefHelp = "A risk is named by its key, such as KRSK-07, read through the exact key filter of the risk list " +
	"with case ignored (KRSK-7 and KRSK-070 never find KRSK-07), or by its id. Assets (KAST-03), controls (KCTL-01) " +
	"and vulnerabilities (KVE-03) are found the same way; requirements by their exact code, such as A.8.13. Nothing " +
	"is matched in part."

func newRiskCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "risk",
		Short: "List, read, create, change, delete, link, review and import the risks of the register",
		Long: "A risk is a scenario on one or more assets: its key (such as KRSK-07, handed out by the API), title, " +
			"owner (a user of the organization, shown with the position set for that user, such as CISO), likelihood and impact from 1 to 5, the score (likelihood × impact) and level the API " +
			"derives from them (1-5 LOW, 6-10 MEDIUM, 11-15 HIGH, 16-25 CRITICAL), the treatment option and plan, " +
			"the residual level, the status, the approval (DRAFT, IN_REVIEW or APPROVED) and the dates of its last " +
			"and next review, which each recorded review sets. It links to the organization's controls that treat it, " +
			"whose ISO 27001 requirements the API derives as the risk's requirements, and to the vulnerabilities " +
			"that make it more likely.\n\n" +
			riskRefHelp,
	}
	cmd.AddCommand(newRiskListCmd(), newRiskGetCmd(), newRiskCreateCmd(), newRiskUpdateCmd(), newRiskDeleteCmd(),
		newRiskLinkCmd(true), newRiskLinkCmd(false), newRiskReviewCmd(), newRiskImportCmd())
	return cmd
}

func newRiskListCmd() *cobra.Command {
	var f compliance.RiskFilter
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the risks",
		Long: "Lists the risks, by default the highest score first. The filters combine: --search matches part of " +
			"the key or the title; --key the one risk with exactly that key; --owner the risks owned by " +
			"that user, by e-mail (case ignored) or user id; --asset, --control and --vulnerability the risks linked to that asset, control or " +
			"vulnerability, each resolved exactly first; --requirement the risks with a linked control that meets " +
			"that requirement; --review-overdue the risks whose next review date has passed or was never set. " +
			"The table shows the date of each risk's last and next review, the owner's name and the owner's position, " +
			"blank when none is set. --sort-by takes " +
			strings.Join(compliance.RiskSortFields, ", ") + "; --sort-dir is ASC or DESC. --requirement is a code of --framework.\n\n" +
			"  oba kazan compliance risk list --treatment acceptance\n" +
			"  oba kazan compliance risk list --asset KAST-03 --status open\n" +
			"  oba kazan compliance risk list --control KCTL-01\n" +
			"  oba kazan compliance risk list --owner ciso@example.com\n" +
			"  oba kazan compliance risk list --review-overdue --sort-by nextReviewOn --sort-dir ASC\n" +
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
	fl.StringVar(&f.Key, "key", "", "list the risk with exactly this key, such as KRSK-07, case ignored")
	fl.StringVar(&f.Status, "status", "", "filter by status: "+strings.Join(compliance.RiskStatuses, ", "))
	fl.StringVar(&f.Treatment, "treatment", "", "filter by treatment: "+strings.Join(compliance.RiskTreatments, ", "))
	fl.StringVar(&f.Approval, "approval", "", "filter by approval: "+strings.Join(compliance.RiskApprovals, ", "))
	fl.StringVar(&f.Owner, "owner", "", "list the risks owned by this user, by e-mail or user id")
	fl.StringVar(&f.Asset, "asset", "", "list the risks on this asset, such as KAST-03")
	fl.StringVar(&f.Control, "control", "", "list the risks linked to this control, by key such as KCTL-01 or by id")
	fl.StringVar(&f.Requirement, "requirement", "", "list the risks with a linked control that meets this requirement, such as A.8.13")
	fl.StringVar(&f.Vulnerability, "vulnerability", "", "list the risks linked to this vulnerability, such as KVE-03")
	fl.StringVar(&f.Framework, "framework", compliance.DefaultFrameworkKey, "key of the framework the --requirement code belongs to")
	fl.BoolVar(&f.ReviewOverdue, "review-overdue", false, "list only the risks whose next review date has passed or was never set")
	fl.StringVar(&f.SortBy, "sort-by", "", "sort field: "+strings.Join(compliance.RiskSortFields, ", "))
	fl.StringVar(&f.SortDir, "sort-dir", "", "sort direction: ASC or DESC")
	return cmd
}

func newRiskGetCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "get <key|id>",
		Short: "Show a risk with its assets, controls, requirements and vulnerabilities",
		Long: "Shows every field of a risk, its owner's name and position, the dates of its last and next review, its assets, the controls that treat it, the requirement codes those " +
			"controls meet (derived, never linked directly) and its vulnerabilities. A key no risk has exits 2.\n\n" +
			riskRefHelp + "\n\n" +
			"  oba kazan compliance risk get KRSK-07\n" +
			"  oba kazan compliance risk get KRSK-07 --json",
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

const riskCreateHelp = `Creates one risk from one JSON object on stdin and prints the key the API hands out, with the
score and level it derives. The keys are the API's field names and the values go to the API
unchanged; a key the API does not know is refused before anything is sent. Enum values are written
as the API names them, such as REDUCTION or IN_TREATMENT; dates as YYYY-MM-DD. An APPROVED risk
needs approvedOn and approvedBy, an IN_REVIEW risk takes both or neither, a DRAFT takes neither;
treatment ACCEPTANCE needs an acceptanceJustification.

A risk needs an owner, a user of the organization. --owner names the user by e-mail (case
ignored) or user id; the user id replaces any ownerId in the object, which otherwise holds the
owner's user id. The owner must be among the reviewers of a review that approves the risk or
accepts its residual risk.

A risk needs at least one asset. --asset names one by its key and may be repeated; the keys are
resolved exactly and their ids replace any assetIds in the object, which otherwise holds the asset
ids. Link controls and vulnerabilities with risk link. Only an organization owner or admin may create one.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance risk create --owner ciso@example.com --asset KAST-03 --asset KAST-04 <<'EOF'
  {"title": "No single source of truth for infrastructure",
   "likelihood": 4, "impact": 4, "treatment": "REDUCTION", "status": "OPEN", "approval": "DRAFT"}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance risk create --owner ciso@example.com --asset KAST-03 < risk.json`

func newRiskCreateCmd() *cobra.Command {
	var assets []string
	var owner string
	cmd := &cobra.Command{
		Use:   "create [--owner <email|user-id>] [--asset KAST-03]...",
		Short: "Create a risk from one JSON object on stdin",
		Long:  riskCreateHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runRiskCreate(cmd, assets, owner)
		},
	}
	cmd.Flags().StringSliceVar(&assets, "asset", nil, "asset key, such as KAST-03; repeat or separate with commas; replaces assetIds")
	cmd.Flags().StringVar(&owner, "owner", "", "the risk's owner, by e-mail or user id; replaces ownerId")
	cmd.SetHelpFunc(fieldHelp(riskCreateHelp, compliance.RiskCreateFields, true))
	return cmd
}

func runRiskCreate(cmd *cobra.Command, assets []string, owner string) error {
	data, obj, err := readCreateObject(cmd)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := compliance.LoadFields(c, compliance.RiskCreateFields)
	if err != nil {
		return err
	}
	created, err := compliance.CreateRisk(c, fields, data, obj, assets, owner)
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created risk %s, score %d (%s)\n", compliance.RiskLabel(created),
		created.Score, created.Level)
	return nil
}

const riskUpdateHelp = `Changes only the fields given in one JSON object on stdin; every other field keeps its value.
"version" is required: the risk's version as 'risk get --json' prints it. When someone changed
the risk since that read, nothing is written and the command says so; run get again and redo the
edit. The command reads the risk, lays the keys over its current values and sends every field
back, since the API replaces them all. Its links go back too: the assets unless assetIds is given
or --asset names assets, which then replace them (with --asset alone, pass only the version), and
the controls and vulnerabilities unless controlIds or vulnerabilityIds is given; [] unlinks all,
though a risk keeps at least one asset. The owner goes back too unless ownerId (a user id) is
given or --owner names a user by e-mail or user id (with --owner alone, pass only the version).
The requirements follow from the controls and are not sent. null clears an optional field. An approval
of DRAFT clears the approval date and approvers unless they are given. A change of likelihood or
impact does not reset the approval. IN_REVIEW keeps the approval date and approvers, so that the
last approval stays visible while the risk is reviewed; record the review with risk review add.
A key the API does not know is refused before anything is sent, and when every key already has
its value nothing is sent.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance risk update KRSK-07 <<'EOF'
  {"version": 5, "likelihood": 2, "residualLevel": "LOW", "approval": "APPROVED", "approvedOn": "2026-11-18",
   "approvedBy": "Merthan Tukus (CISO) and Berkhan Tukus (CEO)"}
  EOF

  oba kazan compliance risk update KRSK-07 --owner ciso@example.com <<'EOF'
  {"version": 6}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance risk update KRSK-07 < patch.json

` + riskRefHelp

func newRiskUpdateCmd() *cobra.Command {
	var assets []string
	var owner string
	cmd := &cobra.Command{
		Use:   "update <key|id> [--owner <email|user-id>] [--asset KAST-03]...",
		Short: "Change the given fields of a risk from one JSON object on stdin, with its version",
		Long:  riskUpdateHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runRiskUpdate(cmd, args[0], assets, owner)
		},
	}
	cmd.Flags().StringSliceVar(&assets, "asset", nil, "asset key, such as KAST-03; repeat or separate with commas; replaces the assets")
	cmd.Flags().StringVar(&owner, "owner", "", "the risk's new owner, by e-mail or user id; replaces ownerId")
	cmd.SetHelpFunc(fieldHelp(riskUpdateHelp, compliance.RiskUpdateFields, false))
	return cmd
}

func runRiskUpdate(cmd *cobra.Command, arg string, assets []string, owner string) error {
	given, err := readUpdateObject(cmd, len(assets) > 0 || strings.TrimSpace(owner) != "")
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := compliance.LoadFields(c, compliance.RiskUpdateFields)
	if err != nil {
		return err
	}
	result, sent, err := compliance.UpdateRisk(c, fields, arg, given, assets, owner)
	if err != nil {
		return err
	}
	if !sent {
		return printUpdate(cmd, "risk", compliance.RiskLabel(result), sent, result.Raw)
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Updated risk %s, score %d (%s)\n", compliance.RiskLabel(result),
		result.Score, result.Level)
	return nil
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
			ok, err := confirmWrite(cmd, yes, fmt.Sprintf("Delete risk %s?", compliance.RiskLabel(r)))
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
	use, short, verb, example := "link", "Link a risk to assets, controls or vulnerabilities", "Adds",
		"  oba kazan compliance risk link KRSK-07 --asset KAST-05 --control KCTL-01 --vulnerability KVE-03"
	if !add {
		use, short, verb, example = "unlink", "Unlink assets, controls or vulnerabilities from a risk", "Removes",
			"  oba kazan compliance risk unlink KRSK-07 --control KCTL-01"
	}
	cmd := &cobra.Command{
		Use:   use + " <key|id> [--asset KAST-03]... [--control KCTL-01]... [--vulnerability KVE-03]...",
		Short: short,
		Long: verb + " the named links of a risk and keeps the others. Every key is resolved exactly before the " +
			"write, which sends every link of the risk with one call against the version just read; a link already " +
			"there (or already absent) changes nothing. A control is named by its key or id, never by its name. The " +
			"risk's requirements follow from its controls. A risk keeps at least one asset, so unlinking its last " +
			"asset is refused. With --json it prints the risk.\n\n" + riskRefHelp +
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
				return err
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
	fl.StringSliceVar(&l.Assets, "asset", nil, "asset key, such as KAST-03; repeat or separate with commas")
	fl.StringSliceVar(&l.Controls, "control", nil, "control key, such as KCTL-01, or id; repeat or separate with commas")
	fl.StringSliceVar(&l.Vulnerabilities, "vulnerability", nil, "vulnerability key, such as KVE-03; repeat or separate with commas")
	return cmd
}

func newRiskImportCmd() *cobra.Command {
	var dryRun, yes bool
	cmd := &cobra.Command{
		Use:   "import <file.csv>",
		Short: "Create and update risks and their links from a CSV file",
		Long: "Reads a CSV file (RFC 4180, UTF-8, Markdown fields quoted, newlines allowed) with the header " +
			"kalkan_id,title,category,owner,likelihood,impact,score,treatment,status,residual_level,approval," +
			"approved_on,approved_by,acceptance_justification,assets,description,treatment_plan and optionally " +
			"controls and vulnerabilities, in any order, one risk per line. owner is the e-mail (case ignored) or " +
			"the user id of the risk's owner, a member of the organization; each distinct owner is resolved once, " +
			"and a file with an owner_role column is refused. Lists are ;-separated (BM-03;BM-04, " +
			"KCTL-01;KCTL-04). kalkan_id is the risk's key in Kalkan, such as R-07, assets holds Kalkan asset keys " +
			"and controls holds the keys of the organization's controls that treat the risk. A file with a " +
			"requirements column is refused: a risk's requirements follow from its controls.\n\n" +
			"Every row is checked first: an invalid value, a score that is not likelihood × impact, inconsistent " +
			"approval fields, an owner who is not a member of the organization, a risk without an asset, an asset that is not imported, a control key no control of " +
			"the organization has or a vulnerability key no vulnerability has refuses the whole file, with every " +
			"bad row listed, before any write, also in a dry run. Keys are matched exactly, never in part. score " +
			"is checked, never sent.\n\n" +
			"Kalkan keys are not kept. A new risk gets the next Kazan key the API hands out, such as KRSK-27, and " +
			"its description ends with the line \"Kalkan: R-07\". A row is the risk whose description has that line, " +
			"updated when a field or a link differs. An asset key is mapped the same way: BM-03 links the asset " +
			"whose description has the line \"Kalkan: BM-03\", which asset import wrote; a key no such line names " +
			"must be the Kazan key of an asset, such as KAST-03. The plan shows each row as Kalkan key → Kazan key, " +
			"\"new\" until the create answers, and the run then prints the keys it got. Each risk gets exactly the " +
			"controls and vulnerabilities of its row when the file has those columns. Risks the file does not " +
			"name are left alone. A new row whose title (trimmed, case ignored) an " +
			"existing risk without the note or an earlier new row already has refuses the file, so a second run " +
			"never creates a risk twice, and a second run of the same file changes nothing. Import the assets " +
			"first.\n\n" +
			"The import prints the plan; --dry-run changes nothing. On a terminal it asks first, unless --yes is " +
			"given; without a terminal, or with --json, it writes only with --yes. With --json it prints the counts " +
			"and the plan.\n\n" +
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
			plan, err := compliance.LoadRiskImport(c, rows)
			if err != nil {
				return err
			}
			return runImport(cmd, importRun{
				what:         "risk",
				writes:       plan.Writes(),
				print:        func() { compliance.PrintRiskImportPlan(cmd.OutOrStdout(), plan) },
				report:       func(dryRun bool, applied int) any { return plan.Report(dryRun, applied) },
				apply:        func() (int, error) { return compliance.ApplyRiskImport(c, plan) },
				printApplied: func() { compliance.PrintCreatedRiskKeys(cmd.OutOrStdout(), plan) },
			}, dryRun, yes)
		},
	}
	cmd.Flags().BoolVar(&dryRun, "dry-run", false, "print the plan and change nothing")
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "apply without asking for confirmation")
	return cmd
}
