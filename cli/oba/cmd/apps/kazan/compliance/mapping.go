package compliance

import (
	"encoding/json"
	"fmt"
	"os"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

func newMappingCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "mapping",
		Short: "Import the links between controls and framework requirements",
	}
	cmd.AddCommand(newMappingImportCmd())
	return cmd
}

func newMappingImportCmd() *cobra.Command {
	var framework string
	var dryRun, yes bool
	cmd := &cobra.Command{
		Use:   "import <file.csv>",
		Short: "Link controls to framework requirements from a CSV file",
		Long: "Reads a CSV file with the header control_key,iso_id,confidence and one link per line, such as " +
			"KCTL-51,A.8.13,high. Every row is checked first: a control key no control has, an id that is no " +
			"requirement of the framework, or a link already on an earlier line refuses the whole file, with every " +
			"bad row listed, before any write. Clause ids (4 to 10) are skipped with a warning, since the catalogue " +
			"holds Annex A only; a control named only on such rows is skipped too and keeps its links. confidence " +
			"is not sent.\n\n" +
			"The import then prints the plan per control and replaces the links of each control the file names " +
			"whose links differ, with one call per control: a control gets exactly the links of its rows in the " +
			"framework, so a link the file lacks is removed. Controls the file does not name are left alone, and a " +
			"second run of the same file changes nothing. --dry-run prints the plan and changes nothing. On a " +
			"terminal it asks first, unless --yes is given. With --json it prints the counts and the plan.\n\n" +
			"  oba kazan compliance mapping import ISO27001_MAPPING.csv --dry-run\n" +
			"  oba kazan compliance mapping import ISO27001_MAPPING.csv --yes",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runMappingImport(cmd, args[0], framework, dryRun, yes)
		},
	}
	cmd.Flags().StringVar(&framework, "framework", compliance.DefaultFrameworkKey, "key of the framework the ids belong to")
	cmd.Flags().BoolVar(&dryRun, "dry-run", false, "print the plan and change nothing")
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "apply without asking for confirmation")
	return cmd
}

func runMappingImport(cmd *cobra.Command, path, framework string, dryRun, yes bool) error {
	f, err := os.Open(path)
	if err != nil {
		return fmt.Errorf("failed to open the mapping file: %w", err)
	}
	rows, err := compliance.ParseMapping(f)
	_ = f.Close()
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	plan, err := compliance.LoadMapping(c, rows, framework)
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	if !jsonout.Enabled() {
		compliance.PrintMappingPlan(out, cmd.ErrOrStderr(), plan)
	}
	changed := plan.Counts().ChangedControls
	if dryRun || changed == 0 {
		if !jsonout.Enabled() {
			if dryRun {
				_, _ = fmt.Fprintln(out, "Dry run: nothing was changed.")
			} else {
				_, _ = fmt.Fprintln(out, "Nothing to change.")
			}
		}
		return jsonresult.SetValue(plan.Report(dryRun, 0))
	}
	if !yes && interactive() {
		confirmed, err := confirm(cmd, fmt.Sprintf("Replace the %s links of %d control(s)?", plan.FrameworkKey, changed))
		if err != nil {
			return err
		}
		if !confirmed {
			// The lookups before the question are not the result of a cancelled run.
			jsonresult.Nothing()
			_, _ = fmt.Fprintln(out, "Cancelled.")
			return nil
		}
	}
	applied, err := compliance.ApplyMapping(c, plan)
	if err != nil {
		// The controls written before the failure stay written; the report says how many.
		encoded, encErr := json.Marshal(plan.Report(false, applied))
		if encErr != nil {
			return fmt.Errorf("failed to encode the JSON output: %w", encErr)
		}
		if setErr := jsonresult.SetPartial(encoded); setErr != nil {
			return setErr
		}
		return fmt.Errorf("%w (%d control(s) were updated before the failure)", err, applied)
	}
	if !jsonout.Enabled() {
		_, _ = fmt.Fprintf(out, "Updated the links of %d control(s).\n", applied)
	}
	return jsonresult.SetValue(plan.Report(false, applied))
}
