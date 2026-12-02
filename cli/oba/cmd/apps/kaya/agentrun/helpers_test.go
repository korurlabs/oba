package agentrun

import (
	"bytes"
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/agentrun"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	idRun    = "0d000000-0000-4000-8000-000000000001"
	idTicket = "0b000000-0000-4000-8000-000000000001"
	headSHA  = "3f1c2b4a5d6e7f8091a2b3c4d5e6f708192a3b4c"

	runsPath  = "/kaya/delivery/agent-runs"
	startPath = runsPath + "/" + idRun + "/start"
	planPath  = runsPath + "/" + idRun + "/plan"

	servedWorkflow = "Served step one: read the brief.\nServed step two: answer every review comment.\n"

	runJSON = `{"data":{"id":"` + idRun + `","ticketId":"` + idTicket + `","agentUserId":"a1","kind":"FIX",` +
		`"state":"QUEUED","createdAt":"2026-12-01T09:00:00Z"}}`
	conflictJSON = `{"success":false,"error":{"code":"KAY_AGW_017","message":"This agent run is not queued, so it cannot start."}}`
	refusedJSON  = `{"success":false,"error":{"code":"KAY_SEC_003","message":"The machine token is missing, unknown, revoked or expired, or its machine is retired."}}`

	// machineToken is the token of the agent's machine on a laptop.
	machineToken = "kyt_agent_machine"
)

// newRoot builds "oba kaya agent-run".
func newRoot() *cobra.Command {
	group := &cobra.Command{Use: "kaya"}
	group.AddCommand(NewCmd())
	root := &cobra.Command{Use: "oba", SilenceUsage: true, SilenceErrors: true}
	root.AddCommand(group)
	return root
}

// newAPI starts a mock API on a laptop: OBA_API_URL points at the mock and KAYA_RECORDER_TOKEN
// holds the agent's machine token. A stored sign-in to Acme and an OBA_TOKEN are there too, so
// a test sees that the run commands send neither.
func newAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	api := clitest.NewMockAPI(t)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	t.Setenv("OBA_API_URL", api.URL())
	t.Setenv("OBA_TOKEN", "oat_must_not_be_sent")
	t.Setenv("KAYA_RECORDER_TOKEN", machineToken)
	return api
}

// newCloudAPI starts a mock API for a cloud run: no stored session and OBA_API_URL pointing at the
// mock. OBA_TOKEN and KAYA_RECORDER_TOKEN are set, so a test sees that neither is sent.
func newCloudAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	t.Setenv("CLAUDE_CODE_REMOTE", "true")
	api := clitest.NewMockAPI(t)
	t.Setenv("OBA_API_URL", api.URL())
	t.Setenv("OBA_TOKEN", "oat_must_not_be_sent")
	t.Setenv("KAYA_RECORDER_TOKEN", "kyt_must_not_be_sent")
	return api
}

func run(t *testing.T, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, newRoot(), "", append([]string{"kaya"}, args...)...)
}

// briefJSON is the answer of a start of a fix run that serves workflow; nil serves none.
func briefJSON(t *testing.T, workflow map[string]any) string {
	t.Helper()
	brief := map[string]any{
		"runId": idRun, "kind": "FIX", "deadlineAt": "2026-12-01T11:00:00Z", "agentUserId": "a1",
		"agentName": "Builder", "ownerName": "Ada Lovelace",
		"workflow":       workflow,
		"ticket":         map[string]any{"id": idTicket, "key": "OPS-12", "title": "Fix the export", "description": "The export drops rows.", "boardId": "b1"},
		"repository":     "korurlabs/sandbox",
		"branch":         "agent/ops-12",
		"approvedPlan":   map[string]any{"versionNumber": 2, "repository": "korurlabs/sandbox", "content": "Change the exporter.", "sha256": "ab", "fileScope": []string{"export/export.go"}, "state": "APPROVED"},
		"earlierPlans":   []any{},
		"reviewComments": []any{map[string]any{"id": 7, "url": "https://github.com/korurlabs/sandbox/pull/5#c7", "authorLogin": "reviewer", "path": "export/export.go", "line": 12, "body": "Keep the header row."}},
		"ciFailures":     []any{map[string]any{"workflowName": "ci", "url": "https://github.com/korurlabs/sandbox/actions/runs/9"}},
		"pullRequest":    map[string]any{"repository": "korurlabs/sandbox", "number": 5, "url": "https://github.com/korurlabs/sandbox/pull/5", "headBranch": "agent/ops-12", "headSha": headSHA},
	}
	encoded, err := json.Marshal(map[string]any{"data": brief})
	if err != nil {
		t.Fatal(err)
	}
	return string(encoded)
}

// workflowJSON is the workflow of a brief, serving content with the hash sha.
func workflowJSON(content, sha string) map[string]any {
	return map[string]any{"name": "agent-run-fix", "versionNumber": 3, "content": content, "sha256": sha}
}

func servedBrief(t *testing.T) string {
	t.Helper()
	return briefJSON(t, workflowJSON(servedWorkflow, agentrun.SHA256(servedWorkflow)))
}

// writeFile writes content to name in a new temporary folder and returns its path.
func writeFile(t *testing.T, name, content string) string {
	t.Helper()
	path := filepath.Join(t.TempDir(), name)
	if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
		t.Fatal(err)
	}
	return path
}

// exitCode is the status the process would end with for err.
func exitCode(err error) int {
	var exitErr *exitcode.Error
	if errors.As(err, &exitErr) {
		return exitErr.Code
	}
	return client.ExitCode(err)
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
