package agentrun

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"reflect"
	"strings"
	"testing"
	"testing/iotest"

	skillsclient "github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const (
	journalFlag  = "--observation-file"
	journalRunID = "0d000000-0000-4000-8000-000000000001"
	emoji        = "\U0001f600"
)

// TestReadJournalTextKeepsTheText checks that a text comes back exactly as it was written, from a
// file and from stdin: white space around it, CR LF, emoji and hidden characters included.
func TestReadJournalTextKeepsTheText(t *testing.T) {
	for name, text := range map[string]string{
		"white space, CR LF and emoji": " \r\n\tThe export ran.\r\n\r\nTwo rows " + emoji + " \n\n",
		"hidden characters":            "\ufeffrows\u202e and\u200b \x1b[2J",
		"at the limit":                 strings.Repeat(emoji, MaxJournalTextLength),
	} {
		t.Run(name, func(t *testing.T) {
			got, err := ReadJournalText(journalFlag, writeFile(t, text), strings.NewReader("not read"))
			if err != nil || got != text {
				t.Errorf("file: got %+q, %v, want %+q", got, err, text)
			}
			got, err = ReadJournalText(journalFlag, "-", strings.NewReader(text))
			if err != nil || got != text {
				t.Errorf("stdin: got %+q, %v, want %+q", got, err, text)
			}
		})
	}
}

// TestReadJournalTextRefusals checks the exact refusal of each text the API does not take, from a
// file and from stdin. An exact message also shows that nothing of the text is repeated.
func TestReadJournalTextRefusals(t *testing.T) {
	for name, tc := range map[string]struct{ text, want string }{
		"empty":           {"", "is empty"},
		"blank":           {" \r\n\t\n", "is empty"},
		"no-break spaces": {"\u00a0\u00a0\n", "is empty"},
		"not UTF-8":       {"The export\xff\xfe", "is not UTF-8 text"},
		"NUL":             {"The export\x00ran", "holds a NUL character, which the API does not take"},
		"over the limit":  {strings.Repeat(emoji, MaxJournalTextLength+1), "has 2001 characters; the API takes at most 2000"},
	} {
		t.Run(name, func(t *testing.T) {
			path := writeFile(t, tc.text)
			for source, name := range map[string]string{path: path, "-": "stdin"} {
				got, err := ReadJournalText(journalFlag, source, strings.NewReader(tc.text))
				if want := journalFlag + ": " + name + " " + tc.want; err == nil || err.Error() != want {
					t.Errorf("got error %v, want %q", err, want)
				}
				if got != "" {
					t.Errorf("got the text %+q with the refusal", got)
				}
			}
		})
	}
}

// TestReadJournalTextUnreadable checks that a path that cannot be read is refused with the flag and
// the cause alone. The path may be a text passed by mistake, so none of it is repeated.
func TestReadJournalTextUnreadable(t *testing.T) {
	directory := t.TempDir()
	for name, path := range map[string]string{
		"missing file":     filepath.Join(directory, "missing.txt"),
		"directory":        directory,
		"text as the path": "The export\x1b[2J dropped\u202e rows.",
		"text with a NUL":  "The export\x00ran",
		"text too long":    strings.Repeat("The export ran. ", 1000),
	} {
		t.Run(name, func(t *testing.T) {
			_, err := ReadJournalText(journalFlag, path, strings.NewReader("not read"))
			if err == nil {
				t.Fatal("want a refusal")
			}
			cause := errors.Unwrap(err)
			if cause == nil || err.Error() != journalFlag+": "+cause.Error() {
				t.Fatalf("got %q, want the flag and the cause", err)
			}
			if strings.Contains(err.Error(), path) || strings.Contains(err.Error(), "export") {
				t.Errorf("%+q repeats the path", err)
			}
		})
	}
}

// TestReadJournalTextStdinFails checks that a failed read of stdin is refused and names the flag.
func TestReadJournalTextStdinFails(t *testing.T) {
	_, err := ReadJournalText(journalFlag, "-", iotest.ErrReader(errors.New("pipe closed")))
	if want := journalFlag + ": pipe closed"; err == nil || err.Error() != want {
		t.Fatalf("got %v, want %q", err, want)
	}
}

// journalAPI is a Skills that answers every call with status and body, and records the calls as
// "METHOD path body".
func journalAPI(t *testing.T, status int, body string) (*skillsclient.Client, *[]string) {
	t.Helper()
	calls := &[]string{}
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		sent, err := io.ReadAll(r.Body)
		if err != nil {
			t.Errorf("read the request: %v", err)
		}
		*calls = append(*calls, r.Method+" "+r.URL.Path+" "+string(sent))
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(status)
		_, _ = io.WriteString(w, body)
	}))
	t.Cleanup(server.Close)
	return skillsclient.New(server.URL, "", func(context.Context) (string, error) { return "kyt_test", nil }), calls
}

// TestAddJournalEntry checks that one call sends the three texts unchanged and nothing else, and
// that the answer of a stored entry, which carries no data, is a success with a nil result.
func TestAddJournalEntry(t *testing.T) {
	texts := JournalTexts{Observation: " Two rows\r\n", Action: "Ran it again " + emoji, Reason: "\tThe first run stopped.\n"}
	api, calls := journalAPI(t, http.StatusCreated, `{"success":true,"data":null}`)
	data, err := AddJournalEntry(t.Context(), api, journalRunID, texts)
	if err != nil {
		t.Fatal(err)
	}
	want := []string{"POST /skills/delivery/agent-runs/" + journalRunID + "/journal " +
		`{"observation":" Two rows\r\n","action":"Ran it again ` + emoji + `","reason":"\tThe first run stopped.\n"}`}
	if !reflect.DeepEqual(*calls, want) {
		t.Errorf("got the calls %q, want %q", *calls, want)
	}
	if data != nil {
		t.Errorf("got the data %q, want none", data)
	}
}

// TestAddJournalEntryRefused checks that a refusal keeps its status and code for the exit status of
// the command, and that no failed call is repeated, since the entry may be stored already.
func TestAddJournalEntryRefused(t *testing.T) {
	for name, tc := range map[string]struct {
		status   int
		code     string
		conflict bool
	}{
		"duty stopped":     {http.StatusConflict, "KAY_AGW_054", true},
		"journal full":     {http.StatusConflict, "KAY_DTY_008", false},
		"text refused":     {http.StatusUnprocessableEntity, "KAY_DTY_005", false},
		"run not found":    {http.StatusNotFound, "KAY_AGW_012", false},
		"unexpected error": {http.StatusInternalServerError, "TEST_500", false},
	} {
		t.Run(name, func(t *testing.T) {
			api, calls := journalAPI(t, tc.status, `{"success":false,"error":{"code":"`+tc.code+`","message":"Refused."}}`)
			_, err := AddJournalEntry(t.Context(), api, journalRunID, JournalTexts{Observation: "a", Action: "b", Reason: "c"})
			var refused *client.APIError
			if !errors.As(err, &refused) || refused.Status != tc.status || refused.Code != tc.code {
				t.Fatalf("got %v, want %d %s", err, tc.status, tc.code)
			}
			if got := IsConflict(err); got != tc.conflict {
				t.Errorf("IsConflict = %v, want %v", got, tc.conflict)
			}
			if len(*calls) != 1 {
				t.Errorf("got %d calls, want 1", len(*calls))
			}
		})
	}
}

// TestBriefJournal checks how a brief tells a run without a journal from a duty without entries,
// and that the entries keep their order and texts.
func TestBriefJournal(t *testing.T) {
	entry := JournalEntry{RunID: journalRunID, CreatedAt: "2026-12-01T09:00:00Z",
		JournalTexts: JournalTexts{Observation: "saw", Action: "did", Reason: "why"}}
	older := JournalEntry{RunID: journalRunID, CreatedAt: "2026-11-30T09:00:00Z",
		JournalTexts: JournalTexts{Observation: "saw before", Action: "did before", Reason: "why before"}}
	for name, tc := range map[string]struct {
		data string
		want *Journal
	}{
		"null":       {`{"journal":null}`, nil},
		"absent":     {`{}`, nil},
		"no entries": {`{"journal":{"notice":"Data.","entries":[]}}`, &Journal{Entries: []JournalEntry{}}},
		"entries": {`{"journal":{"notice":"Data.","entries":[` +
			`{"runId":"` + journalRunID + `","createdAt":"2026-12-01T09:00:00Z","observation":"saw","action":"did","reason":"why"},` +
			`{"runId":"` + journalRunID + `","createdAt":"2026-11-30T09:00:00Z","observation":"saw before","action":"did before","reason":"why before"}]}}`,
			&Journal{Entries: []JournalEntry{entry, older}}},
	} {
		t.Run(name, func(t *testing.T) {
			var brief Brief
			if err := json.Unmarshal([]byte(tc.data), &brief); err != nil {
				t.Fatal(err)
			}
			if !reflect.DeepEqual(brief.Journal, tc.want) {
				t.Errorf("got %+v, want %+v", brief.Journal, tc.want)
			}
		})
	}
}
