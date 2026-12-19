package outreach

import (
	"bufio"
	"encoding/json"
	"errors"
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/otak/outreach"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const outreachConvertTestHelp = `Turns old rehearsal outreaches into test sends of the real one, so that the list shows only
real reach-outs. Each <outreachId> must be a SENT MAIL outreach whose mail went to an internal
address (OTK_VAL_020 otherwise); --into must be a MAIL outreach. Each source becomes a test send
of --into, keeping its address, time, sender, subject, body and attachment names, and is then
deleted with its mail and attachments. It asks for confirmation once; without a terminal to ask
on, pass --yes. The sources are converted one at a time and the run stops at the first error;
the ones converted before it stay converted. --json gives the test sends made, also when the run
stops early. Only an admin or owner of the organization may convert.

  oba otak outreach convert-test <outreachId> <outreachId> --into <targetOutreachId>`

func newConvertTestCmd() *cobra.Command {
	var into string
	var yes bool
	cmd := &cobra.Command{
		Use:   "convert-test <outreachId>... --into <targetOutreachId>",
		Short: "Turn SENT rehearsal outreaches into test sends of another outreach; needs the ADMIN role",
		Long:  outreachConvertTestHelp,
		Args:  cobra.MinimumNArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runOutreachConvertTest(cmd, args, strings.TrimSpace(into), yes)
		},
	}
	cmd.Flags().StringVar(&into, "into", "", "the outreach whose test sends the sources become (required)")
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "convert without asking for confirmation")
	_ = cmd.MarkFlagRequired("into")
	return cmd
}

func runOutreachConvertTest(cmd *cobra.Command, args []string, targetID string, yes bool) error {
	sourceIDs, err := conversionSources(args, targetID)
	if err != nil {
		return err
	}
	if !yes && !stdinIsTerminal() {
		return terminal.ErrDeleteNeedsYes
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	target, sources, err := outreach.ConversionTarget(c.Unrecorded(), sourceIDs, targetID)
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	if !yes {
		src := cmd.InOrStdin()
		confirmed, err := terminal.Confirm(bufio.NewReader(src), src, out, outreach.ConvertQuestion(sources, target))
		if err != nil {
			return err
		}
		if !confirmed {
			jsonresult.Nothing()
			_, _ = fmt.Fprintln(out, "Cancelled.")
			return nil
		}
	}
	converted := make([]client.OutreachTestSend, 0, len(sources))
	for _, source := range sources {
		sent, err := outreach.Convert(c.Unrecorded(), source.ID, target.ID)
		if err != nil {
			if setErr := setConverted(converted); setErr != nil {
				return errors.Join(err, setErr)
			}
			return fmt.Errorf("stopped at outreach %s after %d of %d converted: %w", source.ID, len(converted), len(sources), err)
		}
		converted = append(converted, sent)
		_, _ = fmt.Fprintln(out, outreach.ConvertedLine(source, target))
	}
	return setConverted(converted)
}

// conversionSources trims the source ids and refuses, before any call, an empty one, one given
// twice (the second would find it deleted) and the target itself.
func conversionSources(args []string, targetID string) ([]string, error) {
	if targetID == "" {
		return nil, errors.New("--into needs an outreach id")
	}
	ids := make([]string, 0, len(args))
	seen := make(map[string]bool, len(args))
	for _, arg := range args {
		id := strings.TrimSpace(arg)
		switch {
		case id == "":
			return nil, errors.New("an outreach id is empty")
		case id == targetID:
			return nil, fmt.Errorf("outreach %s is the --into outreach; it cannot become its own test send", id)
		case seen[id]:
			return nil, fmt.Errorf("outreach %s is given twice", id)
		}
		seen[id] = true
		ids = append(ids, id)
	}
	return ids, nil
}

// setConverted makes the test sends made so far the --json result, kept when the run then fails,
// so that a script learns which sources are gone.
func setConverted(converted []client.OutreachTestSend) error {
	if !jsonout.Enabled() {
		return nil
	}
	encoded, err := json.Marshal(converted)
	if err != nil {
		return fmt.Errorf("failed to encode the JSON output: %w", err)
	}
	return jsonresult.SetPartial(encoded)
}
