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

const evidenceRefHelp = "An evidence item is named by its key, such as KEVD-03, read through the exact key filter of the " +
	"evidence list with case ignored (KEVD-3 and KEVD-030 never find KEVD-03), or by its id. Controls are found by their " +
	"exact key, such as KCTL-07, or id. Nothing is matched in part."

func newEvidenceCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "evidence",
		Short: "List, read, create, change, delete, link and import the evidence behind the controls",
		Long: "An evidence item is proof that a control works: its key (such as KEVD-03, handed out by the API), " +
			"title, what it proves, its type and source (a pull request share or a backup run by id, a ticket, or for " +
			"DRILL a drill ticket, by key or id, or FILE for attached files; DEVICE_POSTURE is recorded by Kazan only, " +
			"from a device check), when it was collected and how long it is valid. It links to the controls it " +
			"proves.\n\n" + evidenceRefHelp,
	}
	cmd.AddCommand(newEvidenceListCmd(), newEvidenceGetCmd(), newEvidenceCreateCmd(), newEvidenceUpdateCmd(),
		newEvidenceDeleteCmd(), newEvidenceLinkCmd(true), newEvidenceLinkCmd(false), newEvidenceFileCmd(),
		newEvidenceImportCmd())
	return cmd
}

func newEvidenceListCmd() *cobra.Command {
	var f compliance.EvidenceFilter
	cmd := &cobra.Command{
		Use:   "list",
		Short: "List the evidence",
		Long: "Lists the evidence items with their controls. --search matches part of the key or the title; --key " +
			"the one item with exactly that key; --control the items linked to that control, resolved exactly " +
			"first. --sort-by takes " +
			strings.Join(compliance.EvidenceSortFields, ", ") + "; --sort-dir is ASC or DESC.\n\n" +
			"  oba kazan compliance evidence list --type pull-request\n" +
			"  oba kazan compliance evidence list --control KCTL-07 --json",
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
			list, err := compliance.ListEvidence(c, q)
			if err != nil {
				return err
			}
			return compliance.PrintEvidenceList(cmd.OutOrStdout(), list)
		},
	}
	fl := cmd.Flags()
	fl.StringVar(&f.Search, "search", "", "list the items whose key or title contains this text, case ignored")
	fl.StringVar(&f.Key, "key", "", "list the item with exactly this key, such as KEVD-03, case ignored")
	fl.StringVar(&f.Type, "type", "", "filter by type: "+strings.Join(compliance.EvidenceTypes, ", "))
	fl.StringVar(&f.Control, "control", "", "list the items linked to this control, such as KCTL-07")
	fl.StringVar(&f.SortBy, "sort-by", "", "sort field: "+strings.Join(compliance.EvidenceSortFields, ", "))
	fl.StringVar(&f.SortDir, "sort-dir", "", "sort direction: ASC or DESC")
	return cmd
}

func newEvidenceGetCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "get <key|id>",
		Short: "Show an evidence item with its controls",
		Long: "Shows every field of an evidence item, its source and its controls. A key no item has exits 2.\n\n" +
			evidenceRefHelp + "\n\n" +
			"  oba kazan compliance evidence get KEVD-03\n" +
			"  oba kazan compliance evidence get KEVD-03 --json",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			e, err := compliance.ResolveEvidence(c, args[0])
			if err != nil {
				return err
			}
			// The item comes from a list read kept out of --json, so it is the result.
			if err := jsonresult.Set(e.Raw); err != nil {
				return err
			}
			compliance.PrintEvidence(cmd.OutOrStdout(), e)
			return nil
		},
	}
}

const evidenceCreateHelp = `Creates one evidence item from one JSON object on stdin and prints the key the API hands out.
The keys are the API's field names and the values go to the API unchanged; a key the API does not
know is refused before anything is sent. Dates are YYYY-MM-DD. Type PULL_REQUEST or BACKUP_RUN
needs the id of that pull request share or backup run in pullRequestId or backupRunId. TICKET
and DRILL need the ticket in ticketId, by id or by key (such as OPS-42, resolved through the exact
key filter to exactly one ticket on a board you can read, else exit 2); DRILL takes only a ticket
of type DRILL, and the API refuses any other with KAZ_VAL_087. FILE takes no source, its files
are attachments. DEVICE_POSTURE is recorded by Kazan only, from a device check, and the API
refuses it here with KAZ_VAL_074. Link the item to controls with evidence link. Only an owner or admin may create
one.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance evidence create <<'EOF'
  {"title": "Logs outside the cluster", "type": "PULL_REQUEST",
   "pullRequestId": "0b9d4c1e-0000-4000-8000-000000000207", "collectedAt": "2026-12-05"}
  EOF

  oba kazan compliance evidence create <<'EOF'
  {"title": "Restore drill December", "type": "DRILL", "ticketId": "OPS-42", "collectedAt": "2026-12-05"}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance evidence create < evidence.json`

func newEvidenceCreateCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create an evidence item from one JSON object on stdin",
		Long:  evidenceCreateHelp,
		Args:  cobra.NoArgs,
		RunE:  runEvidenceCreate,
	}
	cmd.SetHelpFunc(fieldHelp(evidenceCreateHelp, compliance.EvidenceCreateFields, true))
	return cmd
}

func runEvidenceCreate(cmd *cobra.Command, _ []string) error {
	data, obj, err := readCreateObject(cmd)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := compliance.LoadFields(c, compliance.EvidenceCreateFields)
	if err != nil {
		return err
	}
	created, err := compliance.CreateEvidence(c, fields, data, obj)
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created evidence %s\n", compliance.EvidenceLabel(created))
	return nil
}

const evidenceUpdateHelp = `Changes only the fields given in one JSON object on stdin; every other field keeps its value.
"version" is required: the item's version as 'evidence get --json' prints it. When someone
changed the item since that read, nothing is written and the command says so; run get again and
redo the edit. The command reads the item, lays the keys over its current values and sends every
field back, since the API replaces them all; its control links too, unless controlIds is given,
which then replaces them ([] unlinks all). null clears the description and validUntil; title, type and
collectedAt cannot be cleared. A new type clears the stored source id unless one is given, so
give the id that goes with it. ticketId takes a ticket id or key, such as OPS-42, resolved to
exactly one ticket; DRILL takes only a ticket of type DRILL (else KAZ_VAL_087). A key the API does not know is refused before anything is sent,
and when every key already has its value nothing is sent.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance evidence update KEVD-03 <<'EOF'
  {"version": 2, "validUntil": "2027-03-31"}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance evidence update KEVD-03 < patch.json

` + evidenceRefHelp

func newEvidenceUpdateCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "update <key|id>",
		Short: "Change the given fields of an evidence item from one JSON object on stdin, with its version",
		Long:  evidenceUpdateHelp,
		Args:  cobra.ExactArgs(1),
		RunE:  runEvidenceUpdate,
	}
	cmd.SetHelpFunc(fieldHelp(evidenceUpdateHelp, compliance.EvidenceUpdateFields, false))
	return cmd
}

func runEvidenceUpdate(cmd *cobra.Command, args []string) error {
	given, err := readUpdateObject(cmd, false)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := compliance.LoadFields(c, compliance.EvidenceUpdateFields)
	if err != nil {
		return err
	}
	result, sent, err := compliance.UpdateEvidence(c, fields, args[0], given)
	if err != nil {
		return err
	}
	return printUpdate(cmd, "evidence", compliance.EvidenceLabel(result), sent, result.Raw)
}

func newEvidenceDeleteCmd() *cobra.Command {
	var yes bool
	cmd := &cobra.Command{
		Use:   "delete <key|id>",
		Short: "Delete an evidence item",
		Long: "Deletes an evidence item with its control links for good; its number is never handed out again. On a " +
			"terminal it asks first, unless --yes is given.\n\n" + evidenceRefHelp,
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			e, err := compliance.ResolveEvidence(c, args[0])
			if err != nil {
				return err
			}
			ok, err := confirmWrite(cmd, yes, fmt.Sprintf("Delete evidence %s?", compliance.EvidenceLabel(e)))
			if err != nil || !ok {
				return err
			}
			if err := compliance.DeleteEvidence(c, e); err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Deleted evidence %s\n", compliance.EvidenceLabel(e))
			return nil
		},
	}
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "delete without asking for confirmation")
	return cmd
}

func newEvidenceLinkCmd(add bool) *cobra.Command {
	var controls []string
	use, short, verb, example := "link", "Link an evidence item to controls", "Adds",
		"  oba kazan compliance evidence link KEVD-03 --control KCTL-07 --control KCTL-12"
	if !add {
		use, short, verb, example = "unlink", "Unlink controls from an evidence item", "Removes",
			"  oba kazan compliance evidence unlink KEVD-03 --control KCTL-12"
	}
	cmd := &cobra.Command{
		Use:   use + " <key|id> --control KCTL-07...",
		Short: short,
		Long: verb + " the named control links of an evidence item and keeps the others, with one call against the " +
			"version just read. Every key is " +
			"resolved exactly before the write; a link already there (or already absent) changes nothing. With " +
			"--json it prints the item.\n\n" + evidenceRefHelp + "\n\n" + example,
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			if len(controls) == 0 {
				return fmt.Errorf("name at least one --control, such as KCTL-07")
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			res, err := compliance.LinkEvidence(c, args[0], controls, add)
			if err != nil {
				return err
			}
			if err := jsonresult.Set(res.Evidence.Raw); err != nil {
				return err
			}
			out := cmd.OutOrStdout()
			if !res.Changed {
				_, _ = fmt.Fprintf(out, "Nothing to change on evidence %s\n", compliance.EvidenceLabel(res.Evidence))
				return nil
			}
			done := "Linked"
			if !add {
				done = "Unlinked"
			}
			_, _ = fmt.Fprintf(out, "%s controls %s on evidence %s\n", done, strings.Join(res.Controls, ", "),
				compliance.EvidenceLabel(res.Evidence))
			return nil
		},
	}
	cmd.Flags().StringSliceVar(&controls, "control", nil, "control key, such as KCTL-07; repeat or separate with commas")
	return cmd
}

func newEvidenceImportCmd() *cobra.Command {
	var dryRun, yes bool
	cmd := &cobra.Command{
		Use:   "import <file.csv>",
		Short: "Create and update evidence and its control links from a CSV file",
		Long: "Reads a CSV file (RFC 4180, UTF-8, Markdown fields quoted, newlines allowed) with the header " +
			"key,title,description,type,source_ref,collected_at,valid_until,controls, in any order, one evidence " +
			"item per line (kalkan_id may stand for key and kctl_hints for controls; description, source_ref, " +
			"valid_until and controls may be missing; other columns are ignored). key is the item's key in Kalkan, " +
			"such as BW-03. type is PULL_REQUEST, TICKET, DRILL, BACKUP_RUN or FILE. source_ref names the source: a pull " +
			"request by its GitHub address (https://github.com/acme/infrastructure/pull/207) or as " +
			"acme/infrastructure#207, found among the PR channel's shares; a ticket by its key, such as OPS-42, of " +
			"type DRILL for a DRILL item; a " +
			"backup run by its id. A FILE item takes no source; its source_ref is shown in the plan, never sent. " +
			"Dates are YYYY-MM-DD. controls is a ;-separated list of control keys (KCTL-06;KCTL-11).\n\n" +
			"Every row is checked first: an invalid value, a valid_until before collected_at, a control key no " +
			"control has, a pull request or ticket that is not found, or a DRILL row whose ticket is not of type " +
			"DRILL refuses the whole file, with every bad row " +
			"listed, before any write, also in a dry run. Keys are matched exactly, never in part. A backup run id " +
			"is checked by the API when it is written.\n\n" +
			"Kalkan keys are not kept. A new item gets the next Kazan key the API hands out, such as KEVD-27, and " +
			"its description ends with the line \"Kalkan: BW-03\". A row is the item whose description has that " +
			"line, updated when a field or a control link differs. Each item gets exactly the controls of its row " +
			"when the file has that column. The plan shows each row as Kalkan key → Kazan key, \"new\" until the " +
			"create answers, and the run then prints the keys it got. A new row whose title (trimmed, case ignored) " +
			"an existing item without the note or an earlier new row already has refuses the file, so a second run " +
			"never creates an item twice, and a second run of the same file changes nothing.\n\n" +
			"FILE items are created without files, since a file can only be uploaded once the item exists: the " +
			"plan marks them, and their files are attached afterwards with evidence file add.\n\n" +
			"The import prints the plan; --dry-run changes nothing. On a terminal it asks first, unless --yes is " +
			"given; without a terminal, or with --json, it writes only with --yes. With --json it prints the counts " +
			"and the plan.\n\n" +
			"  oba kazan compliance evidence import kalkan-evidence.csv --dry-run\n" +
			"  oba kazan compliance evidence import kalkan-evidence.csv --yes\n" +
			"  oba kazan compliance evidence file add KEVD-27 --file restore-test.pdf",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			rows, err := openImport(args[0], "evidence", func(f *os.File) ([]compliance.EvidenceRow, error) {
				return compliance.ParseEvidenceFile(f)
			})
			if err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			plan, err := compliance.LoadEvidenceImport(c, rows)
			if err != nil {
				return err
			}
			return runImport(cmd, importRun{
				what:         "evidence item",
				writes:       plan.Writes(),
				print:        func() { compliance.PrintEvidenceImportPlan(cmd.OutOrStdout(), plan) },
				report:       func(dryRun bool, applied int) any { return plan.Report(dryRun, applied) },
				apply:        func() (int, error) { return compliance.ApplyEvidenceImport(c, plan) },
				printApplied: func() { compliance.PrintCreatedEvidenceKeys(cmd.OutOrStdout(), plan) },
			}, dryRun, yes)
		},
	}
	cmd.Flags().BoolVar(&dryRun, "dry-run", false, "print the plan and change nothing")
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "apply without asking for confirmation")
	return cmd
}
