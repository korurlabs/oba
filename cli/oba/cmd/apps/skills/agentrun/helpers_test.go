package agentrun

import (
	"bytes"
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/skills/agentrun"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	idRun    = "0d000000-0000-4000-8000-000000000001"
	idTicket = "0b000000-0000-4000-8000-000000000001"

	runsPath  = "/skills/delivery/agent-runs"
	startPath = runsPath + "/" + idRun + "/start"
	planPath  = runsPath + "/" + idRun + "/plan"
	failPath  = runsPath + "/" + idRun + "/fail"

	buildWorkflow = ".agents/workflows/agent-run-build.md"

	// runJSON is a queued build run: it has a workflow, and no release until its start reports one.
	runJSON = `{"data":{"id":"` + idRun + `","ticketId":"` + idTicket + `","agentUserId":"a1","kind":"BUILD",` +
		`"state":"QUEUED","workflowPath":"` + buildWorkflow + `","releaseNumber":null,"createdAt":"2026-12-01T09:00:00Z"}}`
	// dutyRunJSON is a queued duty run: it has no ticket, and only its brief names its workflow.
	dutyRunJSON = `{"data":{"id":"` + idRun + `","ticketId":null,"agentUserId":"a1","kind":"DUTY",` +
		`"state":"QUEUED","workflowPath":null,"releaseNumber":null,"createdAt":"2026-12-01T09:00:00Z"}}`
	conflictJSON = `{"success":false,"error":{"code":"KAY_AGW_017","message":"This agent run is not queued, so it cannot start."}}`
	refusedJSON  = `{"success":false,"error":{"code":"KAY_SEC_003","message":"The machine token is missing, unknown, revoked or expired, or its machine is retired."}}`

	// machineToken is the token of the agent's machine on a laptop.
	machineToken = "kyt_agent_machine"
)

// newRoot builds "oba skills agent-run".
func newRoot() *cobra.Command {
	group := &cobra.Command{Use: "skills"}
	group.AddCommand(NewCmd())
	root := &cobra.Command{Use: "oba", SilenceUsage: true, SilenceErrors: true}
	root.AddCommand(group)
	return root
}

// newAPI starts a mock API on a laptop: OBA_API_URL points at the mock and SKILLS_RECORDER_TOKEN
// holds the agent's machine token. A stored sign-in to Acme and an OBA_TOKEN are there too, so
// a test sees that the run commands send neither.
func newAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	api := clitest.NewMockAPI(t)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	t.Setenv("OBA_API_URL", api.URL())
	t.Setenv("OBA_TOKEN", "oat_must_not_be_sent")
	t.Setenv("SKILLS_RECORDER_TOKEN", machineToken)
	return api
}

// newCloudAPI starts a mock API for a cloud run: no stored session and OBA_API_URL pointing at the
// mock. OBA_TOKEN and SKILLS_RECORDER_TOKEN are set, so a test sees that neither is sent.
func newCloudAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	t.Setenv("CLAUDE_CODE_REMOTE", "true")
	api := clitest.NewMockAPI(t)
	t.Setenv("OBA_API_URL", api.URL())
	t.Setenv("OBA_TOKEN", "oat_must_not_be_sent")
	t.Setenv("SKILLS_RECORDER_TOKEN", "kyt_must_not_be_sent")
	return api
}

func run(t *testing.T, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, newRoot(), "", append([]string{"skills"}, args...)...)
}

// briefJSON is the answer of a start of a build run that follows the workflow at workflowPath.
func briefJSON(t *testing.T, workflowPath string) string {
	t.Helper()
	approved := planRef(2, "Change the exporter.", "APPROVED",
		feedback("f1", 2, "APPROVE", "Ada Lovelace", nil, nil, nil, nil))
	return encodeBrief(t, map[string]any{
		"runId": idRun, "kind": "BUILD", "deadlineAt": "2026-12-01T11:00:00Z", "agentUserId": "a1",
		"agentName": "Builder", "ownerName": "Ada Lovelace",
		"workflowPath": workflowPath,
		"ticket":       map[string]any{"id": idTicket, "key": "OPS-12", "title": "Fix the export", "description": "The export drops rows.", "boardId": "b1"},
		"repository":   "korurlabs/sandbox",
		"branch":       "agent/ops-12",
		"approvedPlan": approved,
		"earlierPlans": []any{},
	})
}

// planBriefJSON is the answer of a start of a plan run that follows the plan workflow; a replan
// names the ticket's earlier plan versions, a first plan run none.
func planBriefJSON(t *testing.T, earlierPlans ...any) string {
	t.Helper()
	return encodeBrief(t, map[string]any{
		"runId": idRun, "kind": "PLAN", "deadlineAt": "2026-12-01T11:00:00Z", "agentUserId": "a1",
		"agentName": "Builder", "ownerName": "Ada Lovelace",
		"workflowPath": ".agents/workflows/agent-run-plan.md",
		"ticket":       map[string]any{"id": idTicket, "key": "OPS-12", "title": "Fix the export", "description": "The export drops rows.", "boardId": "b1"},
		"repository":   nil,
		"branch":       nil,
		"approvedPlan": nil,
		"earlierPlans": append([]any{}, earlierPlans...),
	})
}

// dutyBriefJSON is the answer of a start of a duty run with goal that follows the workflow at
// planWorkflow, the one the test release delivers: it has no ticket, repository, branch or plan.
func dutyBriefJSON(t *testing.T, goal string) string {
	t.Helper()
	return encodeBrief(t, map[string]any{
		"runId": idRun, "kind": "DUTY", "deadlineAt": "2026-12-01T11:00:00Z", "agentUserId": "a1",
		"agentName": "Builder", "ownerName": "Ada Lovelace",
		"workflowPath": planWorkflow,
		"goal":         goal,
		"ticket":       nil,
		"repository":   nil,
		"branch":       nil,
		"approvedPlan": nil,
		"earlierPlans": []any{},
		"chatInputs":   []any{},
	})
}

// planRef is a plan version as a brief carries it; reviewState is nil for a version that is not
// the plan's newest.
func planRef(version int, content string, reviewState any, feedback ...any) map[string]any {
	return map[string]any{"versionNumber": version, "repository": "korurlabs/sandbox", "content": content,
		"sha256": agentrun.SHA256(content), "fileScope": []string{"export/export.go"},
		"reviewState": reviewState, "feedback": append([]any{}, feedback...)}
}

// feedback is a reviewer's feedback on a plan version as a brief carries it; reviewer, comment,
// the line anchors and quote may be nil.
func feedback(id string, version int, decision string, reviewer, comment, lineStart, lineEnd, quote any) map[string]any {
	return map[string]any{"id": id, "versionNumber": version,
		"reviewer": map[string]any{"id": "u-" + id, "name": reviewer}, "decision": decision,
		"comment": comment, "lineStart": lineStart, "lineEnd": lineEnd, "quote": quote,
		"createdAt": "2026-12-01T09:30:00Z", "deliveredAt": nil, "deliveredSessionId": nil}
}

func encodeBrief(t *testing.T, brief map[string]any) string {
	t.Helper()
	encoded, err := json.Marshal(map[string]any{"data": brief})
	if err != nil {
		t.Fatal(err)
	}
	return string(encoded)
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
