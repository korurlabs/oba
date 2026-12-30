package agentrun

import (
	"encoding/json"
	"fmt"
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
	journalPath = runsPath + "/" + idRun + "/journal"
	// journalStored is the API's answer to a stored entry.
	journalStored = `{"success":true,"data":null}`
	journalAdded  = "Journal entry added to run " + idRun + ".\n"
	// emoji is one code point and two UTF-16 code units.
	emoji = "\U0001f600"
)

// journalFlags are the flags that name the source of a text, in the order they are read.
var journalFlags = []string{"--observation-file", "--action-file", "--reason-file"}

// journalArgs is a journal call in which each flag reads a valid text from a file, except those
// that sources names. A flag whose source is nil is left out.
func journalArgs(t *testing.T, sources map[string]*string) []string {
	t.Helper()
	args := []string{"agent-run", "journal", "--id", idRun}
	for _, flag := range journalFlags {
		source, given := sources[flag]
		if !given {
			path := writeFile(t, "text.txt", "Text of "+flag+".\n")
			source = &path
		}
		if source != nil {
			args = append(args, flag, *source)
		}
	}
	return args
}

// runWithStdin runs the command like run, with stdin as its standard input.
func runWithStdin(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, newRoot(), stdin, append([]string{"skills"}, args...)...)
}

// assertRefusedLocally checks that a journal call failed with exactly want, printed nothing itself,
// exits 1 and sent nothing to Skills.
func assertRefusedLocally(t *testing.T, api *clitest.MockAPI, out, errOut string, err error, want string) {
	t.Helper()
	if err == nil || err.Error() != want {
		t.Errorf("got error %v, want %q", err, want)
	}
	if code := exitCode(err); code != 1 {
		t.Errorf("exit %d, want 1", code)
	}
	if out != "" || errOut != "" {
		t.Errorf("stdout %q, stderr %q, want nothing", out, errOut)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v, want none", calls)
	}
}

// assertJournalSent checks that one request was sent, the journal call, whose body holds the texts
// of want by their names in the API and nothing else.
func assertJournalSent(t *testing.T, api *clitest.MockAPI, want map[string]any) {
	t.Helper()
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"POST " + journalPath}) {
		t.Fatalf("calls = %v, want one journal call", calls)
	}
	var body map[string]any
	if err := json.Unmarshal([]byte(api.Request("POST "+journalPath).Body), &body); err != nil {
		t.Fatal(err)
	}
	if !reflect.DeepEqual(body, want) {
		t.Errorf("body = %+q\nwant   %+q", body, want)
	}
}

// TestJournalSendsTheTextsAsRead checks that journal sends the three files unchanged, white space
// around a text, CR LF, emoji and hidden characters included, in one request with the machine token
// and no organization, confirms the entry and prints null with --json.
func TestJournalSendsTheTextsAsRead(t *testing.T) {
	texts := map[string]any{
		"observation": " \r\n\tThe export ran.\r\n\r\nTwo rows " + emoji + " \n\n",
		"action":      "\ufeffRan it\u202e again\u200b.\x1b[2J\n",
		"reason":      "The first run <stopped> & \"failed\".",
	}
	files := map[string]*string{}
	for _, name := range []string{"observation", "action", "reason"} {
		path := writeFile(t, name+".txt", texts[name].(string))
		files["--"+name+"-file"] = &path
	}
	api := newAPI(t)
	api.Respond("POST "+journalPath, http.StatusCreated, journalStored)
	flush := captureJSON(t)

	out, errOut, err := run(t, journalArgs(t, files)...)
	if err != nil {
		t.Fatal(err)
	}
	if out != journalAdded || errOut != "" {
		t.Errorf("stdout %q, stderr %q, want %q alone", out, errOut, journalAdded)
	}
	if got := strings.TrimSpace(flush()); got != "null" {
		t.Errorf("--json = %q, want null", got)
	}
	assertJournalSent(t, api, texts)
	if req := api.Request("POST " + journalPath); req.Auth != "Bearer "+machineToken || req.Org != "" {
		t.Errorf("sent Authorization %q and organization %q", req.Auth, req.Org)
	}
}

// TestJournalReadsOneTextFromStdin checks that each of the three flags can take its text from
// stdin, unchanged, while the other two read files.
func TestJournalReadsOneTextFromStdin(t *testing.T) {
	const piped = "\r\n Piped text " + emoji + "\n\n"
	for _, flag := range journalFlags {
		t.Run(flag, func(t *testing.T) {
			api := newAPI(t)
			api.Respond("POST "+journalPath, http.StatusCreated, journalStored)

			out, _, err := runWithStdin(t, piped, journalArgs(t, map[string]*string{flag: new("-")})...)
			if err != nil || out != journalAdded {
				t.Fatalf("output %q, err %v, want %q", out, err, journalAdded)
			}
			want := map[string]any{
				"observation": "Text of --observation-file.\n",
				"action":      "Text of --action-file.\n",
				"reason":      "Text of --reason-file.\n",
			}
			want[strings.TrimSuffix(strings.TrimPrefix(flag, "--"), "-file")] = piped
			assertJournalSent(t, api, want)
		})
	}
}

// TestJournalReadsStdinOnce checks that two or three texts from stdin are refused before any call:
// the first would take all of it and the others would be empty.
func TestJournalReadsStdinOnce(t *testing.T) {
	for _, flags := range [][]string{
		{"--observation-file", "--action-file"},
		{"--observation-file", "--reason-file"},
		{"--action-file", "--reason-file"},
		journalFlags,
	} {
		t.Run(strings.Join(flags, " "), func(t *testing.T) {
			api := newAPI(t)
			sources := map[string]*string{}
			for _, flag := range flags {
				sources[flag] = new("-")
			}
			out, errOut, err := runWithStdin(t, "Piped text.", journalArgs(t, sources)...)
			assertRefusedLocally(t, api, out, errOut, err,
				"only one of --observation-file, --action-file and --reason-file can be -, since stdin is read once")
		})
	}
}

// TestJournalNeedsEveryFlag checks that journal without one of its four flags, or with a blank
// value for it, names that flag and calls nothing.
func TestJournalNeedsEveryFlag(t *testing.T) {
	for _, flag := range append([]string{"--id"}, journalFlags...) {
		t.Run(flag, func(t *testing.T) {
			complete := journalArgs(t, nil)
			at := slices.Index(complete, flag)
			blank := slices.Clone(complete)
			blank[at+1] = " "
			for name, args := range map[string][]string{
				"missing": slices.Delete(slices.Clone(complete), at, at+2),
				"blank":   blank,
			} {
				t.Run(name, func(t *testing.T) {
					api := newAPI(t)
					out, errOut, err := run(t, args...)
					assertRefusedLocally(t, api, out, errOut, err, flag+" is required")
				})
			}
		})
	}
}

// TestJournalRefusesATextTheAPIDoesNotTake checks, for each of the three flags and for a file and
// stdin, that an unusable text is refused before any call. The exact message names the flag and
// shows that nothing of the text is repeated.
func TestJournalRefusesATextTheAPIDoesNotTake(t *testing.T) {
	for name, tc := range map[string]struct{ text, want string }{
		"empty":           {"", "is empty"},
		"blank":           {" \r\n\t\n", "is empty"},
		"no-break spaces": {"\u00a0\u00a0\n", "is empty"},
		"over the limit":  {strings.Repeat(emoji, 2001), "has 2001 characters; the API takes at most 2000"},
		"NUL":             {"The export\x00ran", "holds a NUL character, which the API does not take"},
		"not UTF-8":       {"The export\xff\xfe", "is not UTF-8 text"},
	} {
		for _, flag := range journalFlags {
			path := writeFile(t, "text.txt", tc.text)
			for source, named := range map[string]string{path: path, "-": "stdin"} {
				t.Run(name+", "+flag+", "+filepath.Base(source), func(t *testing.T) {
					api := newAPI(t)
					out, errOut, err := runWithStdin(t, tc.text, journalArgs(t, map[string]*string{flag: &source})...)
					assertRefusedLocally(t, api, out, errOut, err, flag+": "+named+" "+tc.want)
				})
			}
		}
	}
}

// TestJournalTakesATextAtTheLimit checks that 2000 emoji are sent: the API counts code points, and
// the same text has 4000 UTF-16 code units.
func TestJournalTakesATextAtTheLimit(t *testing.T) {
	atLimit := strings.Repeat(emoji, 2000)
	api := newAPI(t)
	api.Respond("POST "+journalPath, http.StatusCreated, journalStored)
	path := writeFile(t, "text.txt", atLimit)

	out, _, err := run(t, journalArgs(t, map[string]*string{
		"--observation-file": &path, "--action-file": &path, "--reason-file": &path})...)
	if err != nil || out != journalAdded {
		t.Fatalf("output %q, err %v, want %q", out, err, journalAdded)
	}
	assertJournalSent(t, api, map[string]any{"observation": atLimit, "action": atLimit, "reason": atLimit})
}

// TestJournalRefusesAFileThatIsNotThere checks that a path that does not exist is refused with the
// flag and the cause, before any call. The path is not repeated, as it may be a text passed by
// mistake: one with an escape sequence and a direction override would control the terminal.
func TestJournalRefusesAFileThatIsNotThere(t *testing.T) {
	for name, path := range map[string]string{
		"missing file":     filepath.Join(t.TempDir(), "missing.txt"),
		"text as the path": "The export\x1b[2J dropped\u202e rows.",
	} {
		for _, flag := range journalFlags {
			t.Run(name+", "+flag, func(t *testing.T) {
				api := newAPI(t)
				out, errOut, err := run(t, journalArgs(t, map[string]*string{flag: &path})...)
				assertRefusedLocally(t, api, out, errOut, err, flag+": no such file or directory")
			})
		}
	}
}

// TestJournalUsesAPathAsGiven checks that white space around a path stays part of the file's name,
// and that only "-" itself is stdin: a "-" with spaces around it names a file.
func TestJournalUsesAPathAsGiven(t *testing.T) {
	t.Run("name that ends in a space", func(t *testing.T) {
		api := newAPI(t)
		api.Respond("POST "+journalPath, http.StatusCreated, journalStored)
		path := writeFile(t, "text.txt ", "Spaced name.")

		out, _, err := run(t, journalArgs(t, map[string]*string{
			"--observation-file": &path, "--action-file": &path, "--reason-file": &path})...)
		if err != nil || out != journalAdded {
			t.Fatalf("output %q, err %v, want %q", out, err, journalAdded)
		}
		assertJournalSent(t, api, map[string]any{"observation": "Spaced name.", "action": "Spaced name.", "reason": "Spaced name."})
	})
	t.Run("dash between spaces", func(t *testing.T) {
		api := newAPI(t)
		out, errOut, err := runWithStdin(t, "Piped text.", journalArgs(t, map[string]*string{
			"--observation-file": new("-"), "--action-file": new(" - ")})...)
		assertRefusedLocally(t, api, out, errOut, err, "--action-file: no such file or directory")
	})
}

// TestJournalTakesNoTextOnTheCommandLine checks that a text given as an argument is refused before
// any call and repeated only quoted, with its control characters escaped, and that no flag beside
// the run's id and the three sources exists that could take one.
func TestJournalTakesNoTextOnTheCommandLine(t *testing.T) {
	const text = "The export\x1b[2J dropped\u202e rows."
	api := newAPI(t)
	out, errOut, err := run(t, append(journalArgs(t, nil), text)...)
	assertRefusedLocally(t, api, out, errOut, err, fmt.Sprintf("unknown command %q for %q", text, "oba skills agent-run journal"))
	if err != nil && strings.ContainsAny(err.Error(), "\x1b\u202e") {
		t.Errorf("%+q holds a control character of the argument", err)
	}

	cmd, _, err := newRoot().Find([]string{"skills", "agent-run", "journal"})
	if err != nil || cmd.Name() != "journal" {
		t.Fatalf("found %q, %v", cmd.Name(), err)
	}
	var flags []string
	cmd.LocalFlags().VisitAll(func(f *pflag.Flag) { flags = append(flags, f.Name) })
	slices.Sort(flags)
	if want := []string{"action-file", "id", "observation-file", "reason-file"}; !slices.Equal(flags, want) {
		t.Errorf("flags = %v, want %v", flags, want)
	}
}

// TestJournalStopsWhenTheRunCannotGoOn checks that an agent work conflict exits 4, so the session
// stops working on the run, with exactly Skills' code and message on stderr.
func TestJournalStopsWhenTheRunCannotGoOn(t *testing.T) {
	for code, message := range map[string]string{
		"KAY_AGW_019": "The run is not running.",
		"KAY_AGW_053": "The run is not a duty run.",
		"KAY_AGW_054": "The duty is stopped.",
	} {
		t.Run(code, func(t *testing.T) {
			api := newAPI(t)
			api.Respond("POST "+journalPath, http.StatusConflict, `{"success":false,"error":{"code":"`+code+`","message":"`+message+`"}}`)

			out, errOut, err := run(t, journalArgs(t, nil)...)
			if got := exitCode(err); got != 4 {
				t.Errorf("exit %d (%v), want 4", got, err)
			}
			if want := "Error: " + code + ": " + message + "\n"; out != "" || errOut != want {
				t.Errorf("stdout %q, stderr %q, want %q on stderr alone", out, errOut, want)
			}
			if calls := api.Calls(); len(calls) != 1 {
				t.Errorf("calls = %v, want one", calls)
			}
		})
	}
}

// TestJournalReportsARefusal checks the exit status and the exact error of every other refusal, and
// that no call is repeated: after a 500 the entry may be stored already. A full journal exits 1 and
// not 4, because the run itself can go on.
func TestJournalReportsARefusal(t *testing.T) {
	for name, tc := range map[string]struct {
		status  int
		code    string
		message string
		exit    int
	}{
		"journal full":        {http.StatusConflict, "KAY_DTY_008", "The run has written all its entries.", 1},
		"observation refused": {http.StatusUnprocessableEntity, "KAY_DTY_005", "The observation is not valid.", 1},
		"action refused":      {http.StatusUnprocessableEntity, "KAY_DTY_006", "The action is not valid.", 1},
		"reason refused":      {http.StatusUnprocessableEntity, "KAY_DTY_007", "The reason is not valid.", 1},
		"run not found":       {http.StatusNotFound, "KAY_AGW_012", "The run was not found.", 2},
		"not the agent":       {http.StatusForbidden, "KAY_AGW_001", "Only an agent may do this.", 3},
		"unexpected error":    {http.StatusInternalServerError, "GEN_SYS_001", "Unexpected error.", 1},
	} {
		t.Run(name, func(t *testing.T) {
			api := newAPI(t)
			api.Respond("POST "+journalPath, tc.status, `{"success":false,"error":{"code":"`+tc.code+`","message":"`+tc.message+`"}}`)

			out, errOut, err := run(t, journalArgs(t, nil)...)
			if want := tc.code + ": " + tc.message; err == nil || err.Error() != want {
				t.Errorf("got error %v, want %q", err, want)
			}
			if got := exitCode(err); got != tc.exit {
				t.Errorf("exit %d, want %d", got, tc.exit)
			}
			// The root command prints the returned error, so the command itself prints nothing.
			if out != "" || errOut != "" {
				t.Errorf("stdout %q, stderr %q, want nothing", out, errOut)
			}
			if calls := api.Calls(); !reflect.DeepEqual(calls, []string{"POST " + journalPath}) {
				t.Errorf("calls = %v, want one journal call", calls)
			}
		})
	}
}

// TestJournalRefusedMachineToken checks that a refused machine token exits 1 and names the token,
// which 'oba login' cannot replace.
func TestJournalRefusedMachineToken(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+journalPath, http.StatusUnauthorized, refusedJSON)

	_, _, err := run(t, journalArgs(t, nil)...)
	if err == nil || !strings.HasPrefix(err.Error(), "KAY_SEC_003: Skills refused the machine token") || exitCode(err) != 1 {
		t.Fatalf("got %v, exit %d", err, exitCode(err))
	}
}
