package agentrun

import (
	"errors"
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/skills/agentrun"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// journalFiles are the paths the three texts of an entry are read from, "-" for stdin.
type journalFiles struct {
	observation string
	action      string
	reason      string
}

// newJournalCmd builds the command that writes a journal entry. No flag takes a text itself: a
// value on the command line passes through the shell, which can change it or run a part of it.
func newJournalCmd() *cobra.Command {
	var runID string
	var files journalFiles
	cmd := &cobra.Command{
		Use:   "journal",
		Short: "Write an entry in the journal of a duty run's duty",
		Long: fmt.Sprintf("Adds an entry to the journal of the duty that run --id works: what the run saw "+
			"(--observation-file), what it did (--action-file) and why (--reason-file). 'start' prints the latest "+
			"entries in the brief of the duty's later runs.\n\n"+
			"All three texts are required. Each is read from a file, or from stdin when its flag is -, which one "+
			"of the three can be; there is no other way to pass a text. A text is sent exactly as read. One that "+
			"is empty or only white space, is not UTF-8, holds a NUL or is over %d characters is refused before "+
			"anything is sent. Every Unicode code point counts as one character, also one above U+FFFF.\n\n"+
			"Put no secret and no personal data in a text: later runs of the duty read it, and an entry cannot be "+
			"changed or removed. For the same reason, do not simply repeat a call whose answer never came (a "+
			"timeout or a 5xx): the entry may be stored already, and a repeat may add it twice.\n\n"+
			"When the run has written all the entries it may (KAY_DTY_008), the command exits 1, not 4: no "+
			"further entry is taken, but the run itself can go on.\n\n"+
			"With --json a stored entry prints null, as the API answers without data.\n\n"+
			"  oba skills agent-run journal --id <run> --observation-file observation.txt --action-file action.txt --reason-file reason.txt",
			agentrun.MaxJournalTextLength),
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runJournal(cmd, runID, files)
		},
	}
	cmd.Flags().StringVar(&runID, "id", "", "the duty run (required)")
	cmd.Flags().StringVar(&files.observation, "observation-file", "", "the file that holds what the run saw, or - for stdin (required)")
	cmd.Flags().StringVar(&files.action, "action-file", "", "the file that holds what the run did, or - for stdin (required)")
	cmd.Flags().StringVar(&files.reason, "reason-file", "", "the file that holds why the run did it, or - for stdin (required)")
	return cmd
}

func runJournal(cmd *cobra.Command, runID string, files journalFiles) error {
	runID, err := required("--id", runID)
	if err != nil {
		return err
	}
	texts, err := readJournalTexts(cmd, files)
	if err != nil {
		return err
	}
	api, err := agentrun.Connect(cmd.Context())
	if err != nil {
		return err
	}
	data, err := agentrun.AddJournalEntry(cmd.Context(), api, runID, texts)
	if err != nil {
		return stopOnConflict(cmd, err)
	}
	if err := jsonresult.Set(data); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Journal entry added to run %s.\n", guardrail.OneLine(runID))
	return nil
}

// readJournalTexts reads the three texts of an entry, once every flag is known to be set and at
// most one of them reads stdin. A path is used as given, white space around it included, because
// it may belong to the file's name; so only "-" itself is stdin.
func readJournalTexts(cmd *cobra.Command, files journalFiles) (agentrun.JournalTexts, error) {
	var texts agentrun.JournalTexts
	sources := []struct {
		flag string
		path string
		text *string
	}{
		{"--observation-file", files.observation, &texts.Observation},
		{"--action-file", files.action, &texts.Action},
		{"--reason-file", files.reason, &texts.Reason},
	}
	fromStdin := 0
	for _, source := range sources {
		if _, err := required(source.flag, source.path); err != nil {
			return agentrun.JournalTexts{}, err
		}
		if source.path == "-" {
			fromStdin++
		}
	}
	if fromStdin > 1 {
		return agentrun.JournalTexts{}, errors.New("only one of --observation-file, --action-file and --reason-file can be -, since stdin is read once")
	}
	for _, source := range sources {
		text, err := agentrun.ReadJournalText(source.flag, source.path, cmd.InOrStdin())
		if err != nil {
			return agentrun.JournalTexts{}, err
		}
		*source.text = text
	}
	return texts, nil
}
