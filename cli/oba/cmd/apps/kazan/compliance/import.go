package compliance

import (
	"encoding/json"
	"fmt"
	"os"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

// importRun is one import: its plan's number of writes, how to print it, its --json report and
// how to apply it. what names one write in the question and the summary, such as "control".
// printApplied, when set, writes what the run wrote that the plan could not show, such as the
// keys the API handed out to created items; it runs after a failed write too.
type importRun struct {
	what         string
	writes       int
	print        func()
	report       func(dryRun bool, applied int) any
	apply        func() (int, error)
	printApplied func()
}

// runImport prints the plan, then writes it unless --dry-run or nothing changes, asking first on a
// terminal unless --yes. Without a terminal to ask on, or with --json, it writes only with --yes: an
// unattended run must never change the organization's data by default. A failed write keeps the
// report of what was written before it as the --json result.
func runImport(cmd *cobra.Command, r importRun, dryRun, yes bool) error {
	out := cmd.OutOrStdout()
	if !jsonout.Enabled() {
		r.print()
	}
	if dryRun || r.writes == 0 {
		if !jsonout.Enabled() {
			if dryRun {
				_, _ = fmt.Fprintln(out, "Dry run: nothing was changed.")
			} else {
				_, _ = fmt.Fprintln(out, "Nothing to change.")
			}
		}
		return jsonresult.SetValue(r.report(dryRun, 0))
	}
	if !yes && !interactive() {
		// The lookups before the refusal are not the result of a run that wrote nothing.
		jsonresult.Nothing()
		return fmt.Errorf("%d %s(s) would be written, but there is no terminal to confirm on (or --json is set); "+
			"pass --yes to write them, or --dry-run to only see the plan; nothing was changed", r.writes, r.what)
	}
	if !yes {
		confirmed, err := confirm(cmd, fmt.Sprintf("Write %d %s(s)?", r.writes, r.what))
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
	applied, err := r.apply()
	if r.printApplied != nil && !jsonout.Enabled() {
		r.printApplied()
	}
	if err != nil {
		// The items written before the failure stay written; the report says how many.
		encoded, encErr := json.Marshal(r.report(false, applied))
		if encErr != nil {
			return fmt.Errorf("failed to encode the JSON output: %w", encErr)
		}
		if setErr := jsonresult.SetPartial(encoded); setErr != nil {
			return setErr
		}
		return fmt.Errorf("%w (%d %s(s) were written before the failure)", err, applied, r.what)
	}
	if !jsonout.Enabled() {
		_, _ = fmt.Fprintf(out, "Wrote %d %s(s).\n", applied, r.what)
	}
	return jsonresult.SetValue(r.report(false, applied))
}

// openImport opens an import file for its parser.
func openImport[T any](path, what string, parse func(*os.File) (T, error)) (T, error) {
	var zero T
	f, err := os.Open(path)
	if err != nil {
		return zero, fmt.Errorf("failed to open the %s file: %w", what, err)
	}
	defer func() { _ = f.Close() }()
	return parse(f)
}
