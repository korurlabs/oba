package outreach

import (
	"encoding/json"
	"errors"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

const (
	sourceOne = "11111111-1111-4111-8111-111111111111"
	sourceTwo = "22222222-2222-4222-8222-222222222222"
)

func sourcePath(id string) string { return outreachesPath + "/" + id }

func conversionRoute(id string) string { return "POST " + sourcePath(id) + "/test-send-conversion" }

func sourceJSON(id, title, outreachType, status string) string {
	return `{"data":{"id":"` + id + `","title":"` + title + `","type":"` + outreachType + `","status":"` + status + `"}}`
}

func convertedJSON(id string) string {
	return `{"data":{"id":"t-` + id + `","outreachId":"` + outreachID + `","sentTo":"ayse@korur.com","attachmentNames":[]}}`
}

// newConvertAPI starts a signed-in mock API with the MAIL target and two SENT MAIL sources whose
// conversions succeed.
func newConvertAPI(t *testing.T, isTerminal bool) *clitest.MockAPI {
	t.Helper()
	api := clitest.NewSignedInAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, isTerminal)
	api.Respond("GET "+outreachPath, http.StatusOK, `{"data":`+outreachJSON("SENT", "")+`}`)
	api.Respond("GET "+sourcePath(sourceOne), http.StatusOK, sourceJSON(sourceOne, "Test mail", "MAIL", "SENT"))
	api.Respond("GET "+sourcePath(sourceTwo), http.StatusOK, sourceJSON(sourceTwo, "Test mail 2", "MAIL", "SENT"))
	api.Respond(conversionRoute(sourceOne), http.StatusCreated, convertedJSON(sourceOne))
	api.Respond(conversionRoute(sourceTwo), http.StatusCreated, convertedJSON(sourceTwo))
	return api
}

func runConvert(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLILines(t, newRoot(), stdin, append([]string{"otak", "outreach", "convert-test"}, args...)...)
}

func convertedLine(id, title string) string {
	return "Converted outreach " + id + " (" + title + ") into a test send of " + outreachID + " (First contact)\n"
}

func conversions(api *clitest.MockAPI) []string {
	var posts []string
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "POST ") {
			posts = append(posts, call)
		}
	}
	return posts
}

func TestOutreachConvertTestWithYes(t *testing.T) {
	api := newConvertAPI(t, false)
	out, _, err := runConvert(t, "", sourceOne, " "+sourceTwo+" ", "--into", outreachID, "--yes")
	if err != nil {
		t.Fatal(err)
	}
	if want := convertedLine(sourceOne, "Test mail") + convertedLine(sourceTwo, "Test mail 2"); out != want {
		t.Errorf("out = %q, want %q", out, want)
	}
	want := []string{"GET " + outreachPath, "GET " + sourcePath(sourceOne), "GET " + sourcePath(sourceTwo),
		conversionRoute(sourceOne), conversionRoute(sourceTwo)}
	if calls := api.Calls(); strings.Join(calls, ",") != strings.Join(want, ",") {
		t.Errorf("calls = %v", calls)
	}
	if body := api.Request(conversionRoute(sourceOne)).Body; body != `{"targetOutreachId":"`+outreachID+`"}` {
		t.Errorf("body = %q", body)
	}
}

func TestOutreachConvertTestAsksOnce(t *testing.T) {
	api := newConvertAPI(t, true)
	out, _, err := runConvert(t, "y\n", sourceOne, sourceTwo, "--into", outreachID)
	if err != nil {
		t.Fatal(err)
	}
	question := "Convert 2 outreach(es) into test sends of " + outreachID + " (First contact) and delete them with their mail and attachments? (y/n) "
	if strings.Count(out, "(y/n)") != 1 || !strings.HasPrefix(out, question) {
		t.Errorf("out = %q", out)
	}
	if len(conversions(api)) != 2 {
		t.Errorf("calls = %v", api.Calls())
	}
}

func TestOutreachConvertTestCancelled(t *testing.T) {
	api := newConvertAPI(t, true)
	buf := startJSON(t)
	out, _, err := runConvert(t, "n\n", sourceOne, "--into", outreachID)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasSuffix(out, "Cancelled.\n") || len(conversions(api)) != 0 {
		t.Errorf("out = %q, calls = %v", out, api.Calls())
	}
	if got := flushedJSON(t, buf); got != "null" {
		t.Errorf("result = %q, want null", got)
	}
}

func TestOutreachConvertTestWithoutTerminalNeedsYes(t *testing.T) {
	api := newConvertAPI(t, false)
	_, _, err := runConvert(t, "", sourceOne, "--into", outreachID)
	if !errors.Is(err, terminal.ErrDeleteNeedsYes) {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestOutreachConvertTestRefusedBeforeAnyCall(t *testing.T) {
	tests := []struct {
		name string
		args []string
		want string
	}{
		{"no into", []string{sourceOne, "--into", " ", "--yes"}, "--into needs an outreach id"},
		{"no source", []string{"--into", outreachID, "--yes"}, "requires at least 1 arg"},
		{"empty source", []string{" ", "--into", outreachID, "--yes"}, "an outreach id is empty"},
		{"source is target", []string{outreachID, "--into", outreachID, "--yes"}, "cannot become its own test send"},
		{"twice", []string{sourceOne, sourceOne, "--into", outreachID, "--yes"}, "is given twice"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newConvertAPI(t, false)
			_, _, err := runConvert(t, "", tt.args...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestOutreachConvertTestRefusedAfterReads(t *testing.T) {
	tests := []struct {
		name, source, want string
	}{
		{"draft source", sourceJSON(sourceTwo, "Draft", "MAIL", "DRAFT"), "is DRAFT; only a SENT outreach"},
		{"call source", sourceJSON(sourceTwo, "Call", "CALL", "SENT"), "is a CALL; only a MAIL outreach"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newConvertAPI(t, false)
			api.Respond("GET "+sourcePath(sourceTwo), http.StatusOK, tt.source)
			_, _, err := runConvert(t, "", sourceOne, sourceTwo, "--into", outreachID, "--yes")
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if posts := conversions(api); len(posts) != 0 {
				t.Errorf("converted: %v", posts)
			}
		})
	}
}

func TestOutreachConvertTestCallTargetRefused(t *testing.T) {
	api := newConvertAPI(t, false)
	api.Respond("GET "+outreachPath, http.StatusOK, `{"data":`+typedOutreachJSON("CALL", "DRAFT", "")+`}`)
	_, _, err := runConvert(t, "", sourceOne, "--into", outreachID, "--yes")
	if err == nil || !strings.Contains(err.Error(), "only a MAIL outreach has test sends") {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestOutreachConvertTestUnknownSourceExits2(t *testing.T) {
	api := newConvertAPI(t, false)
	api.Respond("GET "+sourcePath(sourceTwo), http.StatusNotFound, `{"error":{"code":"OTK_NOT_005","message":"outreach not found"}}`)
	_, _, err := runConvert(t, "", sourceOne, sourceTwo, "--into", outreachID, "--yes")
	if client.ExitCode(err) != 2 || len(conversions(api)) != 0 {
		t.Fatalf("err = %v, exit %d, calls = %v", err, client.ExitCode(err), api.Calls())
	}
}

// The run stops at the first refused source: the second is never tried, the first stays
// converted, and --json still gives the test send made.
func TestOutreachConvertTestStopsAtFirstError(t *testing.T) {
	api := newConvertAPI(t, false)
	api.Respond(conversionRoute(sourceOne), http.StatusUnprocessableEntity,
		`{"error":{"code":"OTK_VAL_020","message":"recipient is not internal"}}`)
	out, _, err := runConvert(t, "", sourceOne, sourceTwo, "--into", outreachID, "--yes")
	if err == nil || !strings.Contains(err.Error(), "stopped at outreach "+sourceOne+" after 0 of 2 converted: OTK_VAL_020") {
		t.Fatalf("err = %v", err)
	}
	if client.ExitCode(err) != 1 || out != "" {
		t.Errorf("exit %d, out = %q", client.ExitCode(err), out)
	}
	if posts := conversions(api); len(posts) != 1 {
		t.Errorf("converted: %v", posts)
	}
}

func TestOutreachConvertTestJSONKeepsConvertedOnFailure(t *testing.T) {
	api := newConvertAPI(t, false)
	api.Respond(conversionRoute(sourceTwo), http.StatusForbidden, `{"error":{"code":"GEN_ACC_001","message":"forbidden"}}`)
	buf := startJSON(t)
	out, _, err := runConvert(t, "", sourceOne, sourceTwo, "--into", outreachID, "--yes")
	if client.ExitCode(err) != 3 || out != convertedLine(sourceOne, "Test mail") {
		t.Fatalf("err = %v, exit %d, out = %q", err, client.ExitCode(err), out)
	}
	var got []client.OutreachTestSend
	if err := json.Unmarshal([]byte(flushedJSON(t, buf)), &got); err != nil {
		t.Fatal(err)
	}
	if len(got) != 1 || got[0].ID != "t-"+sourceOne || len(conversions(api)) != 2 {
		t.Errorf("result = %+v, calls = %v", got, api.Calls())
	}
}

func TestOutreachConvertTestJSONIsTheTestSends(t *testing.T) {
	newConvertAPI(t, false)
	buf := startJSON(t)
	if _, _, err := runConvert(t, "", sourceOne, sourceTwo, "--into", outreachID, "--yes"); err != nil {
		t.Fatal(err)
	}
	var got []client.OutreachTestSend
	if err := json.Unmarshal([]byte(flushedJSON(t, buf)), &got); err != nil {
		t.Fatal(err)
	}
	if len(got) != 2 || got[1].ID != "t-"+sourceTwo || got[1].OutreachID != outreachID {
		t.Errorf("result = %+v", got)
	}
}
