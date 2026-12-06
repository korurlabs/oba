package compliance

import (
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const evidenceRefHelp = "An evidence item is named by its key, such as BW-03, read through the exact key filter of the " +
	"evidence list with case ignored (BW-3 and BW-030 never find BW-03), or by its id. Controls are found by their " +
	"exact key, such as KCTL-07, or id. Nothing is matched in part."

func newEvidenceCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "evidence",
		Short: "List, read, create, change, delete and link the evidence behind the controls",
		Long: "An evidence item is proof that a control works: its key (such as BW-03, handed out by the API), " +
			"title, what it proves, its type and source (a pull request share, a ticket or a backup run by id, or FILE " +
			"for attached files), when it was collected and how long it is valid. It links to the controls it " +
			"proves.\n\n" + evidenceRefHelp,
	}
	cmd.AddCommand(newEvidenceListCmd(), newEvidenceGetCmd(), newEvidenceCreateCmd(), newEvidenceUpdateCmd(),
		newEvidenceDeleteCmd(), newEvidenceLinkCmd(true), newEvidenceLinkCmd(false))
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
	fl.StringVar(&f.Key, "key", "", "list the item with exactly this key, such as BW-03, case ignored")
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
			"  oba kazan compliance evidence get BW-03\n" +
			"  oba kazan compliance evidence get BW-03 --json",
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

type evidenceFlags struct {
	title, description, descriptionFile, typ, source, collectedAt, validUntil string
}

func (f *evidenceFlags) register(cmd *cobra.Command, required string) {
	fl := cmd.Flags()
	fl.StringVar(&f.title, "title", "", "title"+required)
	fl.StringVar(&f.typ, "type", "", "type"+required+": "+strings.Join(compliance.EvidenceTypes, ", "))
	fl.StringVar(&f.source, "source", "", "id of the pull request share, ticket or backup run the type names; none for FILE")
	fl.StringVar(&f.description, "description", "", "what it proves (Markdown)")
	fl.StringVar(&f.descriptionFile, "description-file", "", "read the description from this file; - reads stdin")
	fl.StringVar(&f.collectedAt, "collected-at", "", "date collected, YYYY-MM-DD"+required)
	fl.StringVar(&f.validUntil, "valid-until", "", "date it stops being valid, YYYY-MM-DD, for periodic evidence")
}

func newEvidenceCreateCmd() *cobra.Command {
	var f evidenceFlags
	cmd := &cobra.Command{
		Use:   "create",
		Short: "Create an evidence item",
		Long: "Creates an evidence item; the API hands out its key. --title, --type and --collected-at are required. PULL_REQUEST, " +
			"TICKET and BACKUP_RUN need --source with the id of that pull request share, ticket or backup run; FILE " +
			"takes none, its files are attachments. Every value is checked before any call. Link it to controls " +
			"with evidence link.\n\n" +
			"  oba kazan compliance evidence create --title \"Logs outside the cluster\" --type pull-request \\\n" +
			"    --source 0b9d4c1e-0000-4000-8000-000000000207 --collected-at 2026-12-05",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			description, err := textOrFile(cmd, "description", f.description, "description-file", f.descriptionFile)
			if err != nil {
				return err
			}
			in := compliance.EvidenceInput{Title: f.title, Type: f.typ, Source: f.source,
				CollectedAt: f.collectedAt, ValidUntil: f.validUntil}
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
			created, err := compliance.CreateEvidence(c, in)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Created evidence %s\n", compliance.EvidenceLabel(created))
			return nil
		},
	}
	f.register(cmd, " (required)")
	return cmd
}

func newEvidenceUpdateCmd() *cobra.Command {
	var f evidenceFlags
	cmd := &cobra.Command{
		Use:   "update <key|id>",
		Short: "Change the given fields of an evidence item",
		Long: "Reads the item, lays the given fields over it and sends every field in one PUT, so the others keep " +
			"their values. --description \"\" and --valid-until \"\" clear them; --collected-at cannot be cleared. A new --type " +
			"needs the --source that goes with it.\n\n" + evidenceRefHelp + "\n\n" +
			"  oba kazan compliance evidence update BW-03 --valid-until 2027-03-31",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			description, err := textOrFile(cmd, "description", f.description, "description-file", f.descriptionFile)
			if err != nil {
				return err
			}
			u := compliance.EvidenceUpdate{
				Title: changed(cmd, "title", f.title), Description: description, Type: changed(cmd, "type", f.typ),
				Source: changed(cmd, "source", f.source), CollectedAt: changed(cmd, "collected-at", f.collectedAt),
				ValidUntil: changed(cmd, "valid-until", f.validUntil),
			}
			if err := u.CheckUpdate(); err != nil {
				return err
			}
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			updated, err := compliance.UpdateEvidence(c, args[0], u)
			if err != nil {
				return err
			}
			_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Updated evidence %s\n", compliance.EvidenceLabel(updated))
			return nil
		},
	}
	f.register(cmd, "")
	return cmd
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
			ok, err := confirmDelete(cmd, yes, fmt.Sprintf("Delete evidence %s?", compliance.EvidenceLabel(e)))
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
		"  oba kazan compliance evidence link BW-03 --control KCTL-07 --control KCTL-12"
	if !add {
		use, short, verb, example = "unlink", "Unlink controls from an evidence item", "Removes",
			"  oba kazan compliance evidence unlink BW-03 --control KCTL-12"
	}
	cmd := &cobra.Command{
		Use:   use + " <key|id> --control KCTL-07...",
		Short: short,
		Long: verb + " the named control links of an evidence item and keeps the others, with one call. Every key is " +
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
