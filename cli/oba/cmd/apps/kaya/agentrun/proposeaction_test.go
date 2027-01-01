package agentrun

import (
	"encoding/json"
	"net/http"
	"path/filepath"
	"reflect"
	"slices"
	"strings"
	"testing"

	"github.com/spf13/pflag"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	proposalPath   = runsPath + "/" + idRun + "/action-proposals"
	proposalStored = `{"success":true,"data":null}`
	proposalAdded  = "Action proposed by run " + idRun + "; nothing was run.\n"
	// proposalMarker stands in every value and text of a call that is refused, so an error that
	// repeats a part of one shows it.
	proposalMarker = "zebra"
)

// proposalFlags are the flags that name the source of the values or a text, in the order they are
// read.
var proposalFlags = []string{"--values-file", "--reason-file", "--expectation-file"}

// proposalText is what the file of flag holds unless a test names another source.
func proposalText(flag string) string {
	if flag == "--values-file" {
		return `{"campaign":"` + proposalMarker + `"}`
	}
	return "Text of " + flag + ": " + proposalMarker + ".\n"
}

// proposalArgs is a propose-action call in which each file flag reads a valid file, except those
// that sources names.
func proposalArgs(t *testing.T, sources map[string]string) []string {
	t.Helper()
	args := []string{"agent-run", "propose-action", "--id", idRun, "--kind", "ADS_CAMPAIGN_PAUSE"}
	for _, flag := range proposalFlags {
		source, given := sources[flag]
		if !given {
			source = writeFile(t, "source.txt", proposalText(flag))
		}
		args = append(args, flag, source)
	}
	return args
}

// assertNotRepeated checks that neither err nor stderr holds the marker of the input.
func assertNotRepeated(t *testing.T, errOut string, err error) {
	t.Helper()
	if err != nil && strings.Contains(err.Error(), proposalMarker) {
		t.Errorf("the error %q repeats the input", err)
	}
	if strings.Contains(errOut, proposalMarker) {
		t.Errorf("stderr %q repeats the input", errOut)
	}
}

// assertProposalSent checks that one request was sent, the proposal, whose body holds exactly want.
func assertProposalSent(t *testing.T, api *clitest.MockAPI, want map[string]any) {
	t.Helper()
	assertOneProposalCall(t, api)
	var body map[string]any
	if err := json.Unmarshal([]byte(api.Request("POST "+proposalPath).Body), &body); err != nil {
		t.Fatal(err)
	}
	if !reflect.DeepEqual(body, want) {
		t.Errorf("body = %+q\nwant   %+q", body, want)
	}
}

// assertOneProposalCall checks that the proposal is the only call: it was not repeated, and the run
// was neither failed nor finished.
func assertOneProposalCall(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	if calls := api.Calls(); !slices.Equal(calls, []string{"POST " + proposalPath}) {
		t.Fatalf("calls = %v, want one proposal", calls)
	}
}

// TestProposeActionSendsTheProposal checks that the kind, the values and both texts go out
// unchanged, white space around a text, CR LF and emoji included, in one request with the machine
// token and no organization, and that the command confirms it and prints null with --json.
func TestProposeActionSendsTheProposal(t *testing.T) {
	const (
		reason      = " \r\n\tThe campaign <sample> ran.\r\n\r\nTwo rows " + emoji + " \n\n"
		expectation = "\ufeffFewer \"empty\" visits & more " + emoji + ".\r\n"
	)
	api := newAPI(t)
	api.Respond("POST "+proposalPath, http.StatusCreated, proposalStored)
	flush := captureJSON(t)

	out, errOut, err := run(t, append(proposalArgs(t, map[string]string{
		"--values-file":      writeFile(t, "values.json", "{ \"text\": \" a < b\\r\\n"+emoji+" \",\r\n \"network\": \"sample-network\" }\n"),
		"--reason-file":      writeFile(t, "reason.txt", reason),
		"--expectation-file": writeFile(t, "expectation.txt", expectation),
	}), "--kind", "SOCIAL_POST_PUBLISH")...)
	if err != nil {
		t.Fatal(err)
	}
	if out != proposalAdded || errOut != "" {
		t.Errorf("stdout %q, stderr %q, want %q alone", out, errOut, proposalAdded)
	}
	if got := strings.TrimSpace(flush()); got != "null" {
		t.Errorf("--json = %q, want null", got)
	}
	assertProposalSent(t, api, map[string]any{
		"kind":        "SOCIAL_POST_PUBLISH",
		"values":      map[string]any{"text": " a < b\r\n" + emoji + " ", "network": "sample-network"},
		"reason":      reason,
		"expectation": expectation,
	})
	if req := api.Request("POST " + proposalPath); req.Auth != "Bearer "+machineToken || req.Org != "" {
		t.Errorf("sent Authorization %q and organization %q", req.Auth, req.Org)
	}
}

// TestProposeActionReadsOneFileFromStdin checks that each of the three flags can read stdin while
// the other two read files.
func TestProposeActionReadsOneFileFromStdin(t *testing.T) {
	const pipedText = "\r\n Piped text " + emoji + "\n\n"
	for _, flag := range proposalFlags {
		t.Run(flag, func(t *testing.T) {
			api := newAPI(t)
			api.Respond("POST "+proposalPath, http.StatusCreated, proposalStored)
			want := map[string]any{
				"kind":        "ADS_CAMPAIGN_PAUSE",
				"values":      map[string]any{"campaign": proposalMarker},
				"reason":      proposalText("--reason-file"),
				"expectation": proposalText("--expectation-file"),
			}
			piped := pipedText
			if flag == "--values-file" {
				piped = `{"campaign":"piped-campaign"}`
				want["values"] = map[string]any{"campaign": "piped-campaign"}
			} else {
				want[strings.TrimSuffix(strings.TrimPrefix(flag, "--"), "-file")] = piped
			}

			out, errOut, err := runWithStdin(t, piped, proposalArgs(t, map[string]string{flag: "-"})...)
			if err != nil || out != proposalAdded || errOut != "" {
				t.Fatalf("stdout %q, stderr %q, err %v, want %q alone", out, errOut, err, proposalAdded)
			}
			assertProposalSent(t, api, want)
		})
	}
}

// TestProposeActionPassesTheKindOn checks that a kind the help does not name reaches the server,
// whose list is the only one, with nothing changed but the white space around it.
func TestProposeActionPassesTheKindOn(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+proposalPath, http.StatusCreated, proposalStored)

	out, _, err := run(t, append(proposalArgs(t, nil), "--kind", " Sample_KIND-of-tomorrow ")...)
	if err != nil || out != proposalAdded {
		t.Fatalf("output %q, err %v, want %q", out, err, proposalAdded)
	}
	assertProposalSent(t, api, map[string]any{
		"kind":        "Sample_KIND-of-tomorrow",
		"values":      map[string]any{"campaign": proposalMarker},
		"reason":      proposalText("--reason-file"),
		"expectation": proposalText("--expectation-file"),
	})
}

// TestProposeActionStopsWhenTheRunCannotGoOn checks that an agent work conflict exits 4 with
// exactly Kaya's code and message on stderr, and that nothing else is sent, so the run is not ended.
func TestProposeActionStopsWhenTheRunCannotGoOn(t *testing.T) {
	for code, message := range map[string]string{
		"KAY_AGW_019": "The run is not running.",
		"KAY_AGW_053": "The run is not a duty run.",
		"KAY_AGW_054": "The duty is stopped.",
	} {
		t.Run(code, func(t *testing.T) {
			api := newAPI(t)
			api.Respond("POST "+proposalPath, http.StatusConflict, `{"success":false,"error":{"code":"`+code+`","message":"`+message+`"}}`)

			out, errOut, err := run(t, proposalArgs(t, nil)...)
			if got := exitCode(err); got != 4 {
				t.Errorf("exit %d (%v), want 4", got, err)
			}
			if want := "Error: " + code + ": " + message + "\n"; out != "" || errOut != want {
				t.Errorf("stdout %q, stderr %q, want %q on stderr alone", out, errOut, want)
			}
			assertNotRepeated(t, errOut, err)
			assertOneProposalCall(t, api)
		})
	}
}

// TestProposeActionReportsARefusal checks the exit status and the exact error of every other
// refusal, and that nothing else is sent. The refusals of the proposal itself exit 1 and not 4,
// also those with a 409, because the run can go on.
func TestProposeActionReportsARefusal(t *testing.T) {
	for code, tc := range map[string]struct {
		status  int
		message string
		exit    int
	}{
		"KAY_DTY_013": {http.StatusUnprocessableEntity, "The kind is not on the list.", 1},
		"KAY_DTY_014": {http.StatusUnprocessableEntity, "The values are not valid.", 1},
		"KAY_DTY_015": {http.StatusUnprocessableEntity, "The reason is not valid.", 1},
		"KAY_DTY_016": {http.StatusUnprocessableEntity, "The expectation is not valid.", 1},
		"KAY_DTY_017": {http.StatusConflict, "The duty already has this action.", 1},
		"KAY_DTY_018": {http.StatusConflict, "The run has proposed all its actions.", 1},
		"KAY_DTY_019": {http.StatusUnprocessableEntity, "The value names are not those of the kind.", 1},
		"KAY_DTY_020": {http.StatusUnprocessableEntity, "A value holds a hidden character.", 1},
		"KAY_DTY_027": {http.StatusConflict, "The duty already has this action, approved.", 1},
		"KAY_DTY_029": {http.StatusConflict, "This run made the latest proposal.", 1},
		"KAY_AGW_012": {http.StatusNotFound, "The run was not found.", 2},
		"KAY_AGW_001": {http.StatusForbidden, "The run belongs to another agent.", 3},
		"GEN_SYS_001": {http.StatusInternalServerError, "Unexpected error.", 1},
	} {
		t.Run(code, func(t *testing.T) {
			api := newAPI(t)
			api.Respond("POST "+proposalPath, tc.status, `{"success":false,"error":{"code":"`+code+`","message":"`+tc.message+`"}}`)

			out, errOut, err := run(t, proposalArgs(t, nil)...)
			if want := code + ": " + tc.message; err == nil || err.Error() != want {
				t.Errorf("got error %v, want %q", err, want)
			}
			if got := exitCode(err); got != tc.exit {
				t.Errorf("exit %d, want %d", got, tc.exit)
			}
			// The root command prints the returned error, so the command itself prints nothing.
			if out != "" || errOut != "" {
				t.Errorf("stdout %q, stderr %q, want nothing", out, errOut)
			}
			assertNotRepeated(t, errOut, err)
			assertOneProposalCall(t, api)
		})
	}
}

// TestProposeActionPrintsWhenTheActionIsFreeAgain checks that the refusal of a waiting and of a
// recently refused action ends with the moment the server gave, unchanged, and exits 1: without it
// the agent can not tell a later run when to propose the action again.
func TestProposeActionPrintsWhenTheActionIsFreeAgain(t *testing.T) {
	for code, tc := range map[string]struct{ message, moment string }{
		"KAY_DTY_017": {"The action waits for a verdict.", "2026-03-04T17:06:07.123456Z"},
		"KAY_DTY_028": {"The action was refused recently.", "2026-03-11T05:06:07Z"},
	} {
		t.Run(code, func(t *testing.T) {
			api := newAPI(t)
			api.Respond("POST "+proposalPath, http.StatusConflict, `{"success":false,"error":{"code":"`+code+`","message":"`+tc.message+
				`","errorValues":{"proposableAgainFrom":"`+tc.moment+`"}}}`)

			out, errOut, err := run(t, proposalArgs(t, nil)...)
			if want := code + ": " + tc.message + "\n  proposableAgainFrom: " + tc.moment; err == nil || err.Error() != want {
				t.Errorf("got error %v, want %q", err, want)
			}
			if got := exitCode(err); got != 1 {
				t.Errorf("exit %d, want 1", got)
			}
			if out != "" || errOut != "" {
				t.Errorf("stdout %q, stderr %q, want nothing", out, errOut)
			}
			assertNotRepeated(t, errOut, err)
			assertOneProposalCall(t, api)
		})
	}
}

// TestProposeActionRefusesAFileThatIsNotThere checks that a path that does not exist is refused
// with the flag and the cause alone, before any call: the path may be the text passed by mistake.
func TestProposeActionRefusesAFileThatIsNotThere(t *testing.T) {
	for name, path := range map[string]string{
		"missing file":     filepath.Join(t.TempDir(), proposalMarker+".txt"),
		"text as the path": "The " + proposalMarker + "\x1b[2J campaign\u202e ran.",
	} {
		for _, flag := range proposalFlags {
			t.Run(name+", "+flag, func(t *testing.T) {
				api := newAPI(t)
				out, errOut, err := run(t, proposalArgs(t, map[string]string{flag: path})...)
				assertRefusedLocally(t, api, out, errOut, err, flag+": no such file or directory")
				assertNotRepeated(t, errOut, err)
			})
		}
	}
}

// TestProposeActionRefusesAnUnusableFile checks for each file flag that a file that is too large
// or not valid is refused before any call, with an error that repeats nothing of it.
func TestProposeActionRefusesAnUnusableFile(t *testing.T) {
	longText := strings.Repeat(proposalMarker, 401)
	for name, tc := range map[string]struct{ flag, content, want string }{
		"values too large":      {"--values-file", proposalText("--values-file") + strings.Repeat(" ", 1<<20), "is over 1048576 bytes, the most this command reads"},
		"values not valid":      {"--values-file", `{"campaign":` + proposalMarker + `}`, "is not valid JSON; it must hold one object and nothing after it"},
		"reason too large":      {"--reason-file", longText, "has 2005 characters; the API takes at most 2000"},
		"reason not UTF-8":      {"--reason-file", proposalMarker + "\xff", "is not UTF-8 text"},
		"expectation too large": {"--expectation-file", longText, "has 2005 characters; the API takes at most 2000"},
		"expectation not UTF-8": {"--expectation-file", proposalMarker + "\xff", "is not UTF-8 text"},
	} {
		t.Run(name, func(t *testing.T) {
			api := newAPI(t)
			path := writeFile(t, "source.txt", tc.content)
			// The reader of the two texts names the file it read, the reader of the values does not.
			source := path
			if tc.flag == "--values-file" {
				source = "the file"
			}
			out, errOut, err := run(t, proposalArgs(t, map[string]string{tc.flag: path})...)
			assertRefusedLocally(t, api, out, errOut, err, tc.flag+": "+source+" "+tc.want)
			assertNotRepeated(t, errOut, err)
		})
	}
}

// TestProposeActionRepeatsNoTypedText checks that a text typed on the command line by mistake is
// refused with a fixed text before any call, where cobra itself would quote it.
func TestProposeActionRepeatsNoTypedText(t *testing.T) {
	const (
		text      = "The " + proposalMarker + "\x1b[2J campaign\u202e ran."
		wrongFlag = "a flag is unknown, lacks its value or has a wrong one; see 'oba kaya agent-run propose-action --help'"
	)
	for name, tc := range map[string]struct {
		typed []string
		want  string
	}{
		"argument":           {[]string{text}, "propose-action takes no arguments; the values, the reason and the expectation come from files"},
		"unknown short flag": {[]string{"-x=" + text}, wrongFlag},
		"unknown long flag":  {[]string{"--" + text}, wrongFlag},
		"wrong boolean":      {[]string{"--help=" + text}, wrongFlag},
		"id":                 {[]string{"--id", text}, "--id must be the id of the run, a UUID"},
	} {
		t.Run(name, func(t *testing.T) {
			api := newAPI(t)
			out, errOut, err := run(t, append(proposalArgs(t, nil), tc.typed...)...)
			assertRefusedLocally(t, api, out, errOut, err, tc.want)
			assertNotRepeated(t, errOut, err)
		})
	}
}

// TestProposeActionTakesNoTextOnTheCommandLine checks that the command has no flag beside the
// run's id, the kind and the three sources that could take the values or a text itself.
func TestProposeActionTakesNoTextOnTheCommandLine(t *testing.T) {
	cmd, _, err := newRoot().Find([]string{"kaya", "agent-run", "propose-action"})
	if err != nil || cmd.Name() != "propose-action" {
		t.Fatalf("found %q, %v", cmd.Name(), err)
	}
	var flags []string
	cmd.LocalFlags().VisitAll(func(f *pflag.Flag) { flags = append(flags, f.Name) })
	slices.Sort(flags)
	if want := []string{"expectation-file", "id", "kind", "reason-file", "values-file"}; !slices.Equal(flags, want) {
		t.Errorf("flags = %v, want %v", flags, want)
	}
}

// TestProposeActionNeedsEveryFlag checks that a call without one of the five flags, or with a
// blank value for it, names that flag and calls nothing.
func TestProposeActionNeedsEveryFlag(t *testing.T) {
	for _, flag := range append([]string{"--id", "--kind"}, proposalFlags...) {
		complete := proposalArgs(t, nil)
		at := slices.Index(complete, flag)
		blank := slices.Clone(complete)
		blank[at+1] = " "
		for name, args := range map[string][]string{
			"missing": slices.Delete(slices.Clone(complete), at, at+2),
			"blank":   blank,
		} {
			t.Run(flag+", "+name, func(t *testing.T) {
				api := newAPI(t)
				out, errOut, err := run(t, args...)
				assertRefusedLocally(t, api, out, errOut, err, flag+" is required")
				assertNotRepeated(t, errOut, err)
			})
		}
	}
}

// TestProposeActionReadsStdinOnce checks that two or three sources on stdin are refused before any
// call: the first would take all of it and the others would be empty.
func TestProposeActionReadsStdinOnce(t *testing.T) {
	for _, flags := range [][]string{
		{"--values-file", "--reason-file"},
		{"--values-file", "--expectation-file"},
		{"--reason-file", "--expectation-file"},
		proposalFlags,
	} {
		t.Run(strings.Join(flags, " "), func(t *testing.T) {
			api := newAPI(t)
			sources := map[string]string{}
			for _, flag := range flags {
				sources[flag] = "-"
			}
			out, errOut, err := runWithStdin(t, proposalText("--values-file"), proposalArgs(t, sources)...)
			assertRefusedLocally(t, api, out, errOut, err,
				"only one of --values-file, --reason-file and --expectation-file can be -, since stdin is read once")
			assertNotRepeated(t, errOut, err)
		})
	}
}

// TestProposeActionHelpTellsWhatTheServerTakes checks that the help names the values of every kind
// and the hidden characters that are refused, so an agent can send a valid proposal the first time,
// that it says from when a refused action may be proposed again, and that it does not promise that a
// person judges the proposal.
func TestProposeActionHelpTellsWhatTheServerTakes(t *testing.T) {
	out, _, err := run(t, "agent-run", "propose-action", "--help")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{
		"ADS_CAMPAIGN_PAUSE takes campaign\n",
		"TAGS_TAG_PAUSE takes tag\n",
		"SOCIAL_POST_PUBLISH takes network and text\n",
		"a character that its reader can not see",
		"an emoji written with a variation selector or a zero-width joiner is refused",
		"agent can judge a stored proposal; as of today an approval runs nothing.",
		"KAY_DTY_013 to KAY_DTY_020 and KAY_DTY_027 to KAY_DTY_029 exit 1",
		"KAY_DTY_017: it waits for a verdict. A later run may propose it again from the moment printed\n" +
			"    as proposableAgainFrom, but only if it got no verdict before then.\n",
		"KAY_DTY_028: it was refused less than 7 days ago. A later run may propose it again from the\n" +
			"    moment printed as proposableAgainFrom.\n",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("the help does not hold %q:\n%s", want, out)
		}
	}
	if strings.Contains(out, "person to judge") || strings.Contains(out, "person judges") {
		t.Errorf("the help says that a person judges a proposal:\n%s", out)
	}
}

// TestAgentRunHelpNamesTheExitThatStopsNoRun checks that the help of the group, which tells a
// session to stop working on a run after exit 4, names the one refusal after which the run can go
// on. A session on a ticket run that follows the help would otherwise stop a healthy run.
func TestAgentRunHelpNamesTheExitThatStopsNoRun(t *testing.T) {
	out, _, err := run(t, "agent-run", "--help")
	if err != nil {
		t.Fatal(err)
	}
	want := "The exception is KAY_AGW_053 from 'propose-action': it exits 4 too, but it only means that the run " +
		"works on a ticket, and that run can go on."
	if !strings.Contains(out, want) {
		t.Errorf("the help does not hold %q:\n%s", want, out)
	}
}
