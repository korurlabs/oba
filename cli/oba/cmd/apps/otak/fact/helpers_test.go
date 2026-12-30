package fact

import (
	"bytes"
	"errors"
	"slices"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	idVersion    = "8a1d3c5e-2b4f-4e6a-9c7d-1f2e3a4b5c6d"
	factPath     = "/otak/facts/SAMPLE-KEY-A"
	approvePath  = "/otak/facts/versions/" + idVersion + "/approve"
	storedToken  = "Bearer access-token"
	proposalJSON = `{"key":"SAMPLE-KEY-A","text":"Sample text","source":"Sample source","endDate":"2027-12-31",` +
		`"visibility":"INTERNAL","ownerUserId":"0a000000-0000-4000-8000-000000000001"}`

	missingJSON = `{"error":{"code":"OTK_NOT_015","message":"Fact not found."}}`
	invalidJSON = `{"error":{"code":"OTK_NOT_016","message":"The fact has no valid version."}}`
	// refusedJSON is the API's answer to a caller whose role is too low: a guest who lists, or a member
	// who is no admin and approves. agentJSON is the one to an agent, whatever its role.
	refusedJSON = `{"error":{"code":"ORG_SEC_003","message":"Insufficient role."}}`
	agentJSON   = `{"error":{"code":"AGT_SEC_002","message":"Agents may not do this."}}`
)

// versionJSON is version 2 of SAMPLE-KEY-A in the given status, as the API sends it.
func versionJSON(status string) string {
	return `{"id":"` + idVersion + `","key":"SAMPLE-KEY-A","versionNumber":2,"text":"Sample text\nSecond line",` +
		`"source":"Sample source","endDate":"2027-12-31","visibility":"INTERNAL","status":"` + status + `","createdAt":"2026-12-01T09:00:00Z"}`
}

// block is versionJSON(status) as the commands print it.
func block(status string) string {
	return "Key         SAMPLE-KEY-A\nVersion     2 (" + idVersion + ")\nStatus      " + status + "\n" +
		"Visibility  INTERNAL\nEnd date    2027-12-31 (last valid day, UTC)\nSource      Sample source\n" +
		"Text\n  Sample text\n  Second line\n"
}

// newAPI starts a mock API serving the proposal schema, signed in to clitest.OrgIDAcme, with no
// terminal on stdin.
func newAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, false)
	api := clitest.NewMockAPI(t)
	api.ServeDocs("testdata/api-docs-fact.json")
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	return api
}

// run runs "oba otak fact <args>" in process on a fresh tree.
func run(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, clitest.AppRoot("otak", NewCmd()), stdin, append([]string{"otak", "fact"}, args...)...)
}

// exitCode is the status the process would end with for err, 0 for none.
func exitCode(err error) int {
	if err == nil {
		return 0
	}
	var exitErr *exitcode.Error
	if errors.As(err, &exitErr) {
		return exitErr.Code
	}
	return client.ExitCode(err)
}

// checkFailure fails the test unless the run ended with exit, printed nothing on stdout and named
// message on stderr or in the error that the root prints there.
func checkFailure(t *testing.T, out, errOut string, err error, exit int, message string) {
	t.Helper()
	if code := exitCode(err); code != exit {
		t.Errorf("exit %d (%v), want %d", code, err, exit)
	}
	if out != "" {
		t.Errorf("stdout = %q, want none", out)
	}
	if err != nil && !strings.Contains(errOut+err.Error(), message) {
		t.Errorf("stderr %q, err %v, want %q", errOut, err, message)
	}
}

func checkCalls(t *testing.T, api *clitest.MockAPI, want ...string) {
	t.Helper()
	if got := api.Calls(); !slices.Equal(got, want) {
		t.Errorf("calls = %q, want %q", got, want)
	}
}

// checkNoRequest fails the test when any request was made, a read of the API document included.
func checkNoRequest(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	if reqs := api.Requests(); len(reqs) != 0 {
		t.Errorf("requests = %v, want none", reqs)
	}
}

// captureJSON turns on --json output for the test and returns a function that flushes it.
func captureJSON(t *testing.T) func() string {
	t.Helper()
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	return func() string {
		if err := jsonout.Flush(); err != nil {
			t.Fatal(err)
		}
		return buf.String()
	}
}
