package compliance

import (
	"encoding/json"
	"fmt"
	"io"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

// jsonStdin returns the input of create and update. A terminal on stdin means nothing was piped
// in, so the command fails at once instead of waiting for typed input.
func jsonStdin(cmd *cobra.Command) (io.Reader, error) {
	if stdinIsTerminal() {
		return nil, fmt.Errorf("no JSON on stdin; pass one JSON object, as 'oba kazan compliance %s %s --help' shows",
			cmd.Parent().Name(), cmd.Name())
	}
	return cmd.InOrStdin(), nil
}

// readCreateObject reads the one JSON object of a create: its text, sent as it is, and its keys,
// checked against the API's fields.
func readCreateObject(cmd *cobra.Command) (json.RawMessage, map[string]json.RawMessage, error) {
	in, err := jsonStdin(cmd)
	if err != nil {
		return nil, nil, err
	}
	data, err := terminal.ReadStdin(in)
	if err != nil {
		return nil, nil, err
	}
	obj, err := terminal.ParseObject(data)
	if err != nil {
		return nil, nil, err
	}
	return data, obj, nil
}

// readUpdateObject reads the one JSON object of an update. An empty object is refused unless
// allowEmpty, since it would change nothing.
func readUpdateObject(cmd *cobra.Command, allowEmpty bool) (map[string]json.RawMessage, error) {
	in, err := jsonStdin(cmd)
	if err != nil {
		return nil, err
	}
	given, err := terminal.ReadStdinObject(in)
	if err != nil {
		return nil, err
	}
	if len(given) == 0 && !allowEmpty {
		return nil, terminal.ErrNothingToUpdate
	}
	return given, nil
}

// fieldHelp returns a help function that appends the live fields of source to the command's
// help, the required ones marked when markRequired is set. Without the API it prints the usage
// and the reason, and still succeeds.
func fieldHelp(intro string, source compliance.FieldSource, markRequired bool) func(*cobra.Command, []string) {
	return func(cmd *cobra.Command, args []string) {
		section := "Fields unavailable: "
		if c, err := session.UserClient(); err != nil {
			section += err.Error() + "."
		} else {
			section = compliance.FieldSection(c, source, markRequired)
		}
		cmd.Long = intro + "\n\n" + section
		cmd.Root().HelpFunc()(cmd, args)
	}
}

// printUpdate reports an update: "Updated <what> <label>", or that nothing was sent because every
// given key already had its value. The read is then the --json result.
func printUpdate(cmd *cobra.Command, what, label string, sent bool, raw json.RawMessage) error {
	out := cmd.OutOrStdout()
	if !sent {
		if err := jsonresult.Set(raw); err != nil {
			return err
		}
		_, _ = fmt.Fprintf(out, "Nothing to update: %s %s already has these values.\n", what, label)
		return nil
	}
	_, _ = fmt.Fprintf(out, "Updated %s %s\n", what, label)
	return nil
}
