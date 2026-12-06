package compliance

import (
	"fmt"
	"io"
	"os"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
)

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
