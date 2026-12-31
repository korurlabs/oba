package agentrun

import (
	"encoding/json"
	"errors"
	"net/http"
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"testing"
	"testing/iotest"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const (
	valuesFlag = "--values-file"
	// valuesMarker stands in the refused inputs, so an error that repeats a part of one shows it.
	valuesMarker = "zebra"
)

// checkValuesRefused checks that a read of the values gave no values and exactly the error want,
// without the marker of the input.
func checkValuesRefused(t *testing.T, got json.RawMessage, err error, want string) {
	t.Helper()
	if err == nil {
		t.Fatalf("got no error, want %q", want)
	}
	if err.Error() != want {
		t.Errorf("got the error %q, want %q", err, want)
	}
	if strings.Contains(err.Error(), valuesMarker) {
		t.Errorf("%q repeats the input", err)
	}
	if got != nil {
		t.Errorf("got %d bytes of values with the refusal", len(got))
	}
}

// TestReadActionValuesKeepsTheBytes checks that the values come back exactly as they were written,
// from a file and from stdin: the order, the white space and the escapes included.
func TestReadActionValuesKeepsTheBytes(t *testing.T) {
	const small = `{"campaign":"sample-campaign"}`
	for name, values := range map[string]string{
		"order and white space": " {\r\n\t\"b\" : \"2\",\n  \"a\": \" 1 \" }\n\n",
		"escapes":               `{"text":"\u0061 \ud800 \u003c < & ` + emoji + `","\u0062":"\n"}`,
		"names in two cases":    `{"campaign":"a","Campaign":"b"}`,
		"empty text":            `{"campaign":""}`,
		"empty object":          `{}`,
		"exactly the cap":       small + strings.Repeat(" ", MaxActionValuesBytes-len(small)),
	} {
		t.Run(name, func(t *testing.T) {
			got, err := ReadActionValues(valuesFlag, writeFile(t, values), strings.NewReader("not read"))
			if err != nil || string(got) != values {
				t.Errorf("file: got %d bytes, %v, want the %d bytes as written", len(got), err, len(values))
			}
			got, err = ReadActionValues(valuesFlag, "-", strings.NewReader(values))
			if err != nil || string(got) != values {
				t.Errorf("stdin: got %d bytes, %v, want the %d bytes as written", len(got), err, len(values))
			}
		})
	}
}

// TestReadActionValuesRefusals checks the exact refusal of each input that is not one object of
// texts, from a file and from stdin. Every input that has room for the marker holds it.
func TestReadActionValuesRefusals(t *testing.T) {
	const (
		tooLarge  = "is over 1048576 bytes, the most this command reads"
		notUTF8   = "is not UTF-8 text"
		notJSON   = "is not valid JSON; it must hold one object and nothing after it"
		notObject = "is not a JSON object"
		repeated  = "holds the same name more than once"
		notText   = "holds a value that is not a text; write a number or a boolean in quotes"
		object    = `{"zebra":"zebra"}`
	)
	for name, tc := range map[string]struct{ values, want string }{
		"one byte over the cap":     {object + strings.Repeat(" ", MaxActionValuesBytes+1-len(object)), tooLarge},
		"not UTF-8":                 {"{\"zebra\":\"zebra\xff\"}", notUTF8},
		"empty":                     {"", notJSON},
		"broken JSON":               {`{"zebra":"zebra"`, notJSON},
		"text without quotes":       {"zebra", notJSON},
		"byte order mark":           {"\ufeff" + object, notJSON},
		"second object":             {object + object, notJSON},
		"trailing text":             {object + " zebra", notJSON},
		"array":                     {`["zebra"]`, notObject},
		"text":                      {`"zebra"`, notObject},
		"null":                      {"null", notObject},
		"number Go cannot hold":     {"1e999", notObject},
		"repeated name":             {`{"zebra":"a","b":"zebra","zebra":"c"}`, repeated},
		"repeated name, escaped":    {`{"zebra":"a","\u007aebra":"b"}`, repeated},
		"number as a value":         {`{"zebra":12}`, notText},
		"huge number as a value":    {`{"zebra":1e999}`, notText},
		"boolean as a value":        {`{"zebra":true}`, notText},
		"null as a value":           {`{"zebra":null}`, notText},
		"list as a value":           {`{"zebra":["zebra"]}`, notText},
		"object as a value":         {`{"zebra":{"zebra":"zebra"}}`, notText},
		"number after a valid text": {`{"a":"zebra","zebra":12}`, notText},
	} {
		t.Run(name, func(t *testing.T) {
			got, err := ReadActionValues(valuesFlag, writeFile(t, tc.values), strings.NewReader("not read"))
			checkValuesRefused(t, got, err, valuesFlag+": the file "+tc.want)
			got, err = ReadActionValues(valuesFlag, "-", strings.NewReader(tc.values))
			checkValuesRefused(t, got, err, valuesFlag+": stdin "+tc.want)
		})
	}
}

// TestReadActionValuesUnreadable checks that a source that cannot be read is refused with the flag
// and the cause alone. The path may be the values passed by mistake, so none of it is repeated.
func TestReadActionValuesUnreadable(t *testing.T) {
	directory := filepath.Join(t.TempDir(), valuesMarker)
	if err := os.Mkdir(directory, 0o700); err != nil {
		t.Fatal(err)
	}
	for name, tc := range map[string]struct{ path, want string }{
		"missing file":       {filepath.Join(directory, "missing.json"), "no such file or directory"},
		"directory":          {directory, "is a directory"},
		"values as the path": {`{"campaign":"zebra` + "\x1b[2J\u202e" + `"}`, "no such file or directory"},
		"stdin that fails":   {"-", "pipe closed"},
	} {
		t.Run(name, func(t *testing.T) {
			got, err := ReadActionValues(valuesFlag, tc.path, iotest.ErrReader(errors.New("pipe closed")))
			checkValuesRefused(t, got, err, valuesFlag+": "+tc.want)
		})
	}
}

// endlessReader repeats the marker without end and counts the bytes it gave.
type endlessReader struct{ given int }

func (r *endlessReader) Read(p []byte) (int, error) {
	for i := range p {
		p[i] = valuesMarker[(r.given+i)%len(valuesMarker)]
	}
	r.given += len(p)
	return len(p), nil
}

// TestReadActionValuesStopsAtTheCap checks that a pipe that never ends is refused after the one
// byte that shows it is too large, so it cannot fill the memory.
func TestReadActionValuesStopsAtTheCap(t *testing.T) {
	stdin := &endlessReader{}
	got, err := ReadActionValues(valuesFlag, "-", stdin)
	checkValuesRefused(t, got, err, valuesFlag+": stdin is over 1048576 bytes, the most this command reads")
	if stdin.given > MaxActionValuesBytes+1 {
		t.Errorf("read %d bytes, want at most %d", stdin.given, MaxActionValuesBytes+1)
	}
}

// TestProposeAction checks that one call sends the whole proposal, that an unpaired surrogate goes
// out as it was written and "<" still decodes to itself, and that the answer without data is a
// success with a nil result.
func TestProposeAction(t *testing.T) {
	api, calls := journalAPI(t, http.StatusCreated, `{"success":true,"data":null}`)
	data, err := ProposeAction(t.Context(), api, journalRunID, ActionProposal{
		Kind:        "SOCIAL_POST_PUBLISH",
		Values:      json.RawMessage("{ \"text\": \"a < b\",\n \"campaign\": \"\\ud800\" }\n"),
		Reason:      " Two rows\r\n",
		Expectation: "\tMore visits " + emoji,
	})
	if err != nil {
		t.Fatal(err)
	}
	prefix := "POST /kaya/delivery/agent-runs/" + journalRunID + "/action-proposals "
	want := []string{prefix + `{"kind":"SOCIAL_POST_PUBLISH","values":{"text":"a \u003c b","campaign":"\ud800"},` +
		`"reason":" Two rows\r\n","expectation":"\tMore visits ` + emoji + `"}`}
	if !reflect.DeepEqual(*calls, want) {
		t.Fatalf("got the calls %q, want %q", *calls, want)
	}
	var sent struct{ Values map[string]string }
	if err := json.Unmarshal([]byte(strings.TrimPrefix((*calls)[0], prefix)), &sent); err != nil {
		t.Fatal(err)
	}
	if got := sent.Values["text"]; got != "a < b" {
		t.Errorf("the text decodes to %q, want %q", got, "a < b")
	}
	if data != nil {
		t.Errorf("got the data %q, want none", data)
	}
}

// TestProposeActionRefused checks that a refusal keeps its status and code for the exit status of
// the command, and that no failed call is repeated, since the action may be stored already.
func TestProposeActionRefused(t *testing.T) {
	for name, tc := range map[string]struct {
		status   int
		code     string
		conflict bool
	}{
		"duty stopped":     {http.StatusConflict, "KAY_AGW_054", true},
		"already proposed": {http.StatusConflict, "KAY_DTY_017", false},
		"values refused":   {http.StatusUnprocessableEntity, "KAY_DTY_014", false},
		"run not found":    {http.StatusNotFound, "KAY_AGW_012", false},
		"not allowed":      {http.StatusForbidden, "KAY_AGW_001", false},
		"unexpected error": {http.StatusInternalServerError, "TEST_500", false},
	} {
		t.Run(name, func(t *testing.T) {
			api, calls := journalAPI(t, tc.status, `{"success":false,"error":{"code":"`+tc.code+`","message":"Refused."}}`)
			_, err := ProposeAction(t.Context(), api, journalRunID, ActionProposal{
				Kind: "ADS_CAMPAIGN_PAUSE", Values: json.RawMessage(`{"campaign":"zebra"}`), Reason: "zebra", Expectation: "zebra"})
			var refused *client.APIError
			if !errors.As(err, &refused) || refused.Status != tc.status || refused.Code != tc.code {
				t.Fatalf("got %v, want %d %s", err, tc.status, tc.code)
			}
			if want := tc.code + ": Refused."; err.Error() != want {
				t.Errorf("got the error %q, want %q", err, want)
			}
			if strings.Contains(err.Error(), valuesMarker) {
				t.Errorf("%q repeats the proposal", err)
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
