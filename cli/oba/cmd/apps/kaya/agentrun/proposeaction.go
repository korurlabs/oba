package agentrun

import (
	"errors"
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kaya/agentrun"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// actionFiles are the paths the values and the two texts of a proposed action are read from, "-"
// for stdin.
type actionFiles struct {
	values      string
	reason      string
	expectation string
}

// newProposeActionCmd builds the command with which a duty run proposes a marketing action. No flag
// takes the values or a text itself: they can repeat what a customer wrote, and a command line
// passes through the shell. For the same reason the errors for an argument or a wrong flag are
// fixed texts, as those of cobra quote what was typed.
func newProposeActionCmd() *cobra.Command {
	var runID, kind string
	var files actionFiles
	cmd := &cobra.Command{
		Use:   "propose-action",
		Short: "Propose a marketing action for a duty run's duty",
		Long: fmt.Sprintf("Proposes a marketing action for the duty that run --id works: the kind of action (--kind), "+
			"its values (--values-file), why the run proposes it (--reason-file) and what it should bring about "+
			"(--expectation-file). The command is for duty runs only, not for a run that works on a ticket.\n\n"+
			"The server checks fixed rules and stores a proposal that keeps them; nothing is run. The reviewer "+
			"agent can judge a stored proposal; as of today an approval runs nothing.\n\n"+
			"As of today the kinds are ADS_CAMPAIGN_PAUSE, TAGS_TAG_PAUSE and SOCIAL_POST_PUBLISH. The server "+
			"decides which it takes, and its refusal of any other (KAY_DTY_013) names the current ones.\n\n"+
			"The values file holds one JSON object whose values are all texts, so write a number or a boolean in "+
			"quotes:\n\n"+
			"  {\"campaign\": \"sample-campaign\"}\n\n"+
			"As of today each kind takes exactly these names, all required, no others, and in lower case:\n\n"+
			"  - ADS_CAMPAIGN_PAUSE takes campaign\n"+
			"  - TAGS_TAG_PAUSE takes tag\n"+
			"  - SOCIAL_POST_PUBLISH takes network and text\n\n"+
			"The server alone decides on the names, and its refusal of any others (KAY_DTY_019) lists the current "+
			"ones. It also refuses a value that is empty, only white space or over 2000 characters (KAY_DTY_014), "+
			"and one with a character that its reader can not see, such as a zero-width, direction-changing or "+
			"control character (KAY_DTY_020). Tabs, line breaks, accents and plain emoji are allowed, but an emoji "+
			"written with a variation selector or a zero-width joiner is refused.\n\n"+
			"A file that is not such an object, holds a name twice or is over %d bytes is refused before anything "+
			"is sent.\n\n"+
			"The reason and the expectation are sent exactly as read. One that is empty or only white space, is "+
			"not UTF-8, holds a NUL or is over %d characters is refused before anything is sent. Every Unicode "+
			"code point counts as one character, also one above U+FFFF.\n\n"+
			"All three files are required. One of them can be stdin, when its flag is -; there is no other way to "+
			"pass the values or a text.\n\n"+
			"Put no secret and no personal data in the values or in a text.\n\n"+
			"The call is sent once. After an answer that never came (a timeout or a 5xx), repeating the same call "+
			"is safe: one run never stores the same kind and values twice. KAY_DTY_017, KAY_DTY_027, KAY_DTY_028 "+
			"or KAY_DTY_029 then means that the duty already has the action. It does not say whether the lost "+
			"call, an earlier one or another run stored it, nor which reason and expectation were stored.\n\n"+
			"What these codes say about the action the duty already has:\n\n"+
			"  - KAY_DTY_017: it waits for a verdict. A later run may propose it again from the moment printed\n"+
			"    as proposableAgainFrom, but only if it got no verdict before then.\n"+
			"  - KAY_DTY_027: it is approved, so it can not be proposed again.\n"+
			"  - KAY_DTY_028: it was refused less than 7 days ago. A later run may propose it again from the\n"+
			"    moment printed as proposableAgainFrom.\n"+
			"  - KAY_DTY_029: this run made its latest proposal, so only a later run may propose it again.\n\n"+
			"Exit codes: 0 the proposal is stored; 4 the API refused the call with a 409 and an agent work code "+
			"(KAY_AGW_...); 2 not found; 3 refused; 1 any other error. What they mean for the run:\n\n"+
			"  - KAY_DTY_013 to KAY_DTY_020 and KAY_DTY_027 to KAY_DTY_029 exit 1, and the run can go on. After\n"+
			"    KAY_DTY_018 it has proposed all the actions it may. A refusal before anything is sent exits 1\n"+
			"    too, and the run can go on.\n"+
			"  - KAY_AGW_019 (the run is not running) and KAY_AGW_054 (its duty is stopped) exit 4: stop working\n"+
			"    on the run.\n"+
			"  - KAY_AGW_053 exits 4 too, but it only means that the run works on a ticket. That run is healthy\n"+
			"    and can go on without this command.\n\n"+
			"With --json a stored proposal prints null, as the API answers without data.\n\n"+
			"  oba kaya agent-run propose-action --id <duty run> --kind ADS_CAMPAIGN_PAUSE --values-file values.json --reason-file reason.txt --expectation-file expectation.txt",
			agentrun.MaxActionValuesBytes, agentrun.MaxJournalTextLength),
		Args: func(_ *cobra.Command, args []string) error {
			if len(args) > 0 {
				return errors.New("propose-action takes no arguments; the values, the reason and the expectation come from files")
			}
			return nil
		},
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runProposeAction(cmd, runID, kind, files)
		},
	}
	cmd.Flags().StringVar(&runID, "id", "", "the duty run (required)")
	cmd.Flags().StringVar(&kind, "kind", "", "the kind of action, such as ADS_CAMPAIGN_PAUSE (required)")
	cmd.Flags().StringVar(&files.values, "values-file", "", "the file that holds the values as a JSON object of texts, or - for stdin (required)")
	cmd.Flags().StringVar(&files.reason, "reason-file", "", "the file that holds why the run proposes the action, or - for stdin (required)")
	cmd.Flags().StringVar(&files.expectation, "expectation-file", "", "the file that holds what the action should bring about, or - for stdin (required)")
	cmd.SetFlagErrorFunc(func(*cobra.Command, error) error {
		return errors.New("a flag is unknown, lacks its value or has a wrong one; see 'oba kaya agent-run propose-action --help'")
	})
	return cmd
}

func runProposeAction(cmd *cobra.Command, runID, kind string, files actionFiles) error {
	runID, err := required("--id", runID)
	if err != nil {
		return err
	}
	kind, err = required("--kind", kind)
	if err != nil {
		return err
	}
	// The id becomes a part of the URL, which a connection error and --debug print, so a text passed
	// here by mistake must not get that far.
	if !userinput.IsID(runID) {
		return errors.New("--id must be the id of the run, a UUID")
	}
	proposal, err := readActionProposal(cmd, kind, files)
	if err != nil {
		return err
	}
	api, err := agentrun.Connect(cmd.Context())
	if err != nil {
		return err
	}
	data, err := agentrun.ProposeAction(cmd.Context(), api, runID, proposal)
	if err != nil {
		return stopOnConflict(cmd, err)
	}
	if err := jsonresult.Set(data); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Action proposed by run %s; nothing was run.\n", guardrail.OneLine(runID))
	return nil
}

// readActionProposal reads the values, the reason and the expectation of an action of kind, once
// every flag is known to be set and at most one of them reads stdin. A path is used as given, white
// space around it included, because it may belong to the file's name; so only "-" itself is stdin.
func readActionProposal(cmd *cobra.Command, kind string, files actionFiles) (agentrun.ActionProposal, error) {
	sources := []struct {
		flag string
		path string
	}{
		{"--values-file", files.values},
		{"--reason-file", files.reason},
		{"--expectation-file", files.expectation},
	}
	fromStdin := 0
	for _, source := range sources {
		if _, err := required(source.flag, source.path); err != nil {
			return agentrun.ActionProposal{}, err
		}
		if source.path == "-" {
			fromStdin++
		}
	}
	if fromStdin > 1 {
		return agentrun.ActionProposal{}, errors.New("only one of --values-file, --reason-file and --expectation-file can be -, since stdin is read once")
	}
	values, err := agentrun.ReadActionValues("--values-file", files.values, cmd.InOrStdin())
	if err != nil {
		return agentrun.ActionProposal{}, err
	}
	reason, err := agentrun.ReadJournalText("--reason-file", files.reason, cmd.InOrStdin())
	if err != nil {
		return agentrun.ActionProposal{}, err
	}
	expectation, err := agentrun.ReadJournalText("--expectation-file", files.expectation, cmd.InOrStdin())
	if err != nil {
		return agentrun.ActionProposal{}, err
	}
	return agentrun.ActionProposal{Kind: kind, Values: values, Reason: reason, Expectation: expectation}, nil
}
