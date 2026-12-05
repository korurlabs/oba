package compliance

import (
	"encoding/json"
	"fmt"
	"io"
	"os"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

// notYetAvailable wraps the RunE of cmd and its subcommands so that a 501 from the API, which the
// asset, risk and evidence endpoints answer until the backend serves them, reads as "not available
// yet" rather than as a bare status.
func notYetAvailable(cmd *cobra.Command) *cobra.Command {
	if run := cmd.RunE; run != nil {
		cmd.RunE = func(c *cobra.Command, args []string) error {
			return compliance.Unavailable(run(c, args))
		}
	}
	for _, sub := range cmd.Commands() {
		notYetAvailable(sub)
	}
	return cmd
}

// textOrFile is the value of a text flag, or the content of its file flag (- reads stdin), and
// whether either was given. Both at once are refused.
func textOrFile(cmd *cobra.Command, textFlag, text, fileFlag, file string) (*string, error) {
	textSet, fileSet := cmd.Flags().Changed(textFlag), cmd.Flags().Changed(fileFlag)
	switch {
	case textSet && fileSet:
		return nil, fmt.Errorf("give --%s or --%s, not both", textFlag, fileFlag)
	case fileSet:
		var data []byte
		var err error
		if file == "-" {
			data, err = io.ReadAll(cmd.InOrStdin())
		} else {
			data, err = os.ReadFile(file)
		}
		if err != nil {
			return nil, fmt.Errorf("failed to read --%s: %w", fileFlag, err)
		}
		s := string(data)
		return &s, nil
	case textSet:
		return &text, nil
	}
	return nil, nil
}

// confirmDelete asks before a delete on a terminal unless yes; it reports whether to go on, and
// prints "Cancelled." with a null --json result when not.
func confirmDelete(cmd *cobra.Command, yes bool, question string) (bool, error) {
	if yes || !interactive() {
		return true, nil
	}
	confirmed, err := confirm(cmd, question)
	if err != nil {
		return false, err
	}
	if !confirmed {
		// The lookup before the question is not the result of a cancelled run.
		jsonresult.Nothing()
		_, _ = fmt.Fprintln(cmd.OutOrStdout(), "Cancelled.")
	}
	return confirmed, nil
}

// importRun is one import: its plan's number of writes, how to print it, its --json report and
// how to apply it.
type importRun struct {
	what   string
	writes int
	print  func()
	report func(dryRun bool, applied int) any
	apply  func() (int, error)
}

// runImport prints the plan, then writes it unless --dry-run or nothing changes, asking first on a
// terminal unless --yes, as mapping import does.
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
	if !yes && interactive() {
		confirmed, err := confirm(cmd, fmt.Sprintf("Write %d %s(s)?", r.writes, r.what))
		if err != nil {
			return err
		}
		if !confirmed {
			jsonresult.Nothing()
			_, _ = fmt.Fprintln(out, "Cancelled.")
			return nil
		}
	}
	applied, err := r.apply()
	if err != nil {
		// The items written before the failure stay written; the report says how many.
		encoded, encErr := json.Marshal(r.report(false, applied))
		if encErr != nil {
			return fmt.Errorf("failed to encode the JSON output: %w", encErr)
		}
		if setErr := jsonresult.SetPartial(encoded); setErr != nil {
			return setErr
		}
		return fmt.Errorf("%w (%d %s(s) were written before the failure)", compliance.Unavailable(err), applied, r.what)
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
