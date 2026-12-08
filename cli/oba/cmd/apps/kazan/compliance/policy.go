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

const policyRefHelp = "A policy is named by its key, such as KPOL-07, read through the exact key filter of the " +
	"policy list with case ignored (KPOL-7 and KPOL-070 never find KPOL-07), or by its id. Controls are named by " +
	"their key (KCTL-82), id or exact name. Nothing is matched in part."

func newPolicyCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "policy",
		Short: "List, read, create, change, review, delete and import the policies of the register",
		Long: "A policy is a text the organization commits to: its key (such as KPOL-07, handed out by the API), " +
			"title, owner (a role), text in Markdown, the months between two reviews with the last and next " +
			"review day, and the controls it covers. A policy that exists is in force; one entered by mistake " +
			"or no longer in force is deleted. Creating or reviewing a policy sets its last review to today and " +
			"its next review one interval later.\n\n" + policyRefHelp,
	}
	cmd.AddCommand(newPolicyListCmd(), newPolicyGetCmd(), newPolicyCreateCmd(), newPolicyUpdateCmd(),
		newPolicyReviewCmd(), newPolicyDeleteCmd(), newPolicyImportCmd())
	return cmd
}

func newPolicyListCmd() *cobra.Command {
	var f compliance.PolicyFilter
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the policies",
		Long: "Lists the policies without their text, by key unless --sort-by is given. The filters combine: " +
			"--search matches part of the key or the title; --key the one policy with exactly that key; --owner " +
			"a role exactly, case ignored; --control the policies that cover that control, resolved exactly " +
			"first; --review-due the policies whose next review is today or earlier. --sort-by takes " +
			strings.Join(compliance.PolicySortFields, ", ") + "; --sort-dir is ASC or DESC.\n\n" +
			"  oba kazan compliance policy list --review-due\n" +
			"  oba kazan compliance policy list --control KCTL-82 --json",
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
			list, err := compliance.ListPolicies(c, q)
			if err != nil {
				return err
			}
			return compliance.PrintPolicies(cmd.OutOrStdout(), list)
		},
	}
	fl := cmd.Flags()
	fl.StringVar(&f.Search, "search", "", "list the policies whose key or title contains this text, case ignored")
	fl.StringVar(&f.Key, "key", "", "list the policy with exactly this key, such as KPOL-07, case ignored")
	fl.StringVar(&f.Owner, "owner", "", "filter by owning role, exactly, case ignored")
	fl.StringVar(&f.Control, "control", "", "list the policies that cover this control, such as KCTL-82")
	fl.BoolVar(&f.ReviewDue, "review-due", false, "list only the policies whose next review is today or earlier")
	fl.StringVar(&f.SortBy, "sort-by", "", "sort field: "+strings.Join(compliance.PolicySortFields, ", "))
	fl.StringVar(&f.SortDir, "sort-dir", "", "sort direction: ASC or DESC")
	return cmd
}

func newPolicyGetCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "get <key|id>",
		Short: "Show a policy with its text and controls",
		Long: "Shows every field of a policy, its controls and its text. A key no policy has exits 2.\n\n" +
			policyRefHelp + "\n\n" +
			"  oba kazan compliance policy get KPOL-07\n" +
			"  oba kazan compliance policy get KPOL-07 --json",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			p, err := compliance.ResolvePolicy(c, args[0])
			if err != nil {
				return err
			}
			// The policy comes from reads kept out of --json, so its detail is the result.
			if err := jsonresult.Set(p.Raw); err != nil {
				return err
			}
			compliance.PrintPolicy(cmd.OutOrStdout(), p)
			return nil
		},
	}
}

const policyCreateHelp = `Creates one policy from one JSON object on stdin and prints the key the API hands out. The keys
are the API's field names and the values go to the API unchanged; a key the API does not know is
refused before anything is sent. The policy is in force from creation: its last review is today
and its next review one interval later. reviewIntervalMonths is 1 to 36.

--body-file reads the text from a Markdown file and replaces any body in the object. --control
names a control by its key, id or exact name and may be repeated; the controls are resolved
exactly and their ids replace any controlIds in the object, which otherwise holds the control ids
([] for none). Only an owner or admin may create one.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance policy create --body-file access-control.md --control KCTL-82 <<'EOF'
  {"title": "Access control policy", "ownerRole": "CISO", "reviewIntervalMonths": 12, "controlIds": []}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance policy create --body-file access-control.md < policy.json`

func newPolicyCreateCmd() *cobra.Command {
	var bodyFile string
	var controls []string
	cmd := &cobra.Command{
		Use:   "create [--body-file text.md] [--control KCTL-82]...",
		Short: "Create a policy from one JSON object on stdin",
		Long:  policyCreateHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runPolicyCreate(cmd, bodyFile, controls)
		},
	}
	cmd.Flags().StringVar(&bodyFile, "body-file", "", "Markdown file with the policy text; replaces body")
	cmd.Flags().StringSliceVar(&controls, "control", nil, "control key, id or name, such as KCTL-82; repeat or separate with commas; replaces controlIds")
	cmd.SetHelpFunc(fieldHelp(policyCreateHelp, compliance.PolicyCreateFields, true))
	return cmd
}

func runPolicyCreate(cmd *cobra.Command, bodyFile string, controls []string) error {
	extras, err := policyExtras(cmd, bodyFile, controls)
	if err != nil {
		return err
	}
	data, obj, err := readCreateObject(cmd)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := compliance.LoadFields(c, compliance.PolicyCreateFields)
	if err != nil {
		return err
	}
	created, err := compliance.CreatePolicy(c, fields, data, obj, extras)
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created policy %s, next review %s\n", compliance.PolicyLabel(created),
		created.NextReviewOn)
	return nil
}

const policyUpdateHelp = `Changes only the fields given in one JSON object on stdin; every other field keeps its value.
"version" is required: the policy's version as 'policy get --json' prints it. When someone changed
the policy since that read, nothing is written and the command says so; run get again and redo the
edit. The command reads the policy, lays the keys over its current values and sends every field
back, since the API replaces them all; the text is overwritten, with no history. The controls go
back too, unless controlIds is given or --control names controls, which then replace them ([]
unlinks all). A new reviewIntervalMonths moves the next review to the last review plus the new
interval. --body-file reads the new text from a Markdown file; with --body-file or --control alone,
pass only the version. When every key already has its value nothing is sent.

  oba kazan compliance policy update KPOL-07 --body-file access-control.md <<'EOF'
  {"version": 3}
  EOF

  oba kazan compliance policy update KPOL-07 < patch.json

` + policyRefHelp

func newPolicyUpdateCmd() *cobra.Command {
	var bodyFile string
	var controls []string
	cmd := &cobra.Command{
		Use:   "update <key|id> [--body-file text.md] [--control KCTL-82]...",
		Short: "Change the given fields of a policy from one JSON object on stdin, with its version",
		Long:  policyUpdateHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runPolicyUpdate(cmd, args[0], bodyFile, controls)
		},
	}
	cmd.Flags().StringVar(&bodyFile, "body-file", "", "Markdown file with the new policy text; replaces body")
	cmd.Flags().StringSliceVar(&controls, "control", nil, "control key, id or name, such as KCTL-82; repeat or separate with commas; replaces the controls")
	cmd.SetHelpFunc(fieldHelp(policyUpdateHelp, compliance.PolicyUpdateFields, false))
	return cmd
}

func runPolicyUpdate(cmd *cobra.Command, arg, bodyFile string, controls []string) error {
	extras, err := policyExtras(cmd, bodyFile, controls)
	if err != nil {
		return err
	}
	given, err := readUpdateObject(cmd, extras.Body != nil || len(controls) > 0)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := compliance.LoadFields(c, compliance.PolicyUpdateFields)
	if err != nil {
		return err
	}
	result, sent, err := compliance.UpdatePolicy(c, fields, arg, given, extras)
	if err != nil {
		return err
	}
	return printUpdate(cmd, "policy", compliance.PolicyLabel(result), sent, result.Raw)
}

// policyExtras reads the body file, when one is named, before any call.
func policyExtras(cmd *cobra.Command, bodyFile string, controls []string) (compliance.PolicyExtras, error) {
	extras := compliance.PolicyExtras{Controls: controls}
	if !cmd.Flags().Changed("body-file") {
		return extras, nil
	}
	if strings.TrimSpace(bodyFile) == "" {
		return extras, fmt.Errorf("--body-file cannot be empty; name a Markdown file")
	}
	text, err := os.ReadFile(bodyFile)
	if err != nil {
		return extras, fmt.Errorf("failed to read the policy text: %w", err)
	}
	body := string(text)
	extras.Body = &body
	return extras, nil
}

func newPolicyReviewCmd() *cobra.Command {
	var version int64
	cmd := &cobra.Command{
		Use:   "review <key|id> [--version N]",
		Short: "Mark a policy reviewed today",
		Long: "Marks a policy reviewed: its last review becomes today and its next review one interval later; " +
			"the text and controls stay. --version is the version of the text you read, as 'policy get --json' " +
			"prints it: when the policy changed since, nothing is written and the command says so. Without " +
			"--version the version just read is sent. Only an owner or admin may review one.\n\n" + policyRefHelp +
			"\n\n  oba kazan compliance policy review KPOL-07 --version 3",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			var read *int64
			if cmd.Flags().Changed("version") {
				if version < 0 {
					return fmt.Errorf("--version must be 0 or more, got %d", version)
				}
				read = &version
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			p, err := compliance.ReviewPolicy(c, args[0], read)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Reviewed policy %s, next review %s\n", compliance.PolicyLabel(p),
				p.NextReviewOn)
			return nil
		},
	}
	cmd.Flags().Int64Var(&version, "version", 0, "the policy version the review is based on")
	return cmd
}

func newPolicyDeleteCmd() *cobra.Command {
	var yes bool
	cmd := &cobra.Command{
		Use:   "delete <key|id>",
		Short: "Delete a policy",
		Long: "Deletes a policy entered by mistake or no longer in force, with its control links; it is gone from " +
			"lists and details, and its number is never handed out again. On a terminal it asks first, unless " +
			"--yes is given.\n\n" + policyRefHelp,
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			p, err := compliance.ResolvePolicy(c, args[0])
			if err != nil {
				return err
			}
			ok, err := confirmWrite(cmd, yes, fmt.Sprintf("Delete policy %s?", compliance.PolicyLabel(p)))
			if err != nil || !ok {
				return err
			}
			if err := compliance.DeletePolicy(c, p); err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Deleted policy %s\n", compliance.PolicyLabel(p))
			return nil
		},
	}
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "delete without asking for confirmation")
	return cmd
}

func newPolicyImportCmd() *cobra.Command {
	var dryRun, yes, deleteKalkan bool
	cmd := &cobra.Command{
		Use:   "import",
		Short: "Create policies from the Kalkan policy pages",
		Long: "Reads every Kalkan page directly below " + compliance.KalkanPoliciesPath + " whose slug is a POL key, " +
			"such as POL-09, with its English title and text, and creates the policy KPOL-09 (with the policy key " +
			"prefix of the settings): the title without its POL key, the owner CISO, a review every 12 months and " +
			"the English text as the body, with no controls. Policies are created like any other, so their review " +
			"dates start today. A page without an English title and text refuses the whole run, before any write, " +
			"also in a dry run.\n\n" +
			"A page whose key a policy with the same title (trimmed, case ignored) has is unchanged, so a second run " +
			"creates nothing; a policy with that key and another title refuses the run. The API hands out the next " +
			"number: pages are created in ascending number and the Kalkan number is kept when the counter lines up; " +
			"otherwise the plan shows the key the page will get, and a page whose key no policy has is found by its " +
			"title. A create answered with another key than planned stops the run.\n\n" +
			"The plan also lists every other Kalkan page whose text names a POL key, such as a link to " +
			compliance.KalkanPoliciesPath + "/POL-09, with the Kazan key that replaces each one. With " +
			"--delete-kalkan, and only after every create succeeded, each imported page moves to the Kalkan trash " +
			"with the pages below it.\n\n" +
			"The import prints the plan; --dry-run changes nothing. On a terminal it asks first, unless --yes is " +
			"given; without a terminal, or with --json, it writes only with --yes. With --json it prints the counts, " +
			"the plan and the referring pages.\n\n" +
			"  oba kazan compliance policy import --dry-run\n" +
			"  oba kazan compliance policy import --delete-kalkan --yes",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			plan, err := compliance.LoadPolicyImport(c, deleteKalkan)
			if err != nil {
				return err
			}
			what := "policy"
			if deleteKalkan {
				what = "write"
			}
			return runImport(cmd, importRun{
				what:         what,
				writes:       plan.Writes(),
				print:        func() { compliance.PrintPolicyImportPlan(cmd.OutOrStdout(), plan) },
				report:       func(dryRun bool, applied int) any { return plan.Report(dryRun, applied) },
				apply:        func() (int, error) { return compliance.ApplyPolicyImport(c, plan) },
				printApplied: func() { compliance.PrintPolicyImportResult(cmd.OutOrStdout(), plan) },
			}, dryRun, yes)
		},
	}
	cmd.Flags().BoolVar(&dryRun, "dry-run", false, "print the plan and change nothing")
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "apply without asking for confirmation")
	cmd.Flags().BoolVar(&deleteKalkan, "delete-kalkan", false,
		"after every create succeeded, move the imported Kalkan pages to the Kalkan trash")
	return cmd
}
