package agentrun

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"fmt"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// runsPath is where an agent's machine works its runs; the machine token alone opens it.
const runsPath = "/kaya/delivery/agent-runs"

// startRequest is the body of a start: the cloud session that works the run, and its link.
type startRequest struct {
	SessionID  string  `json:"sessionId"`
	SessionURL *string `json:"sessionUrl"`
}

// planRequest is the body of a plan submit.
type planRequest struct {
	Repository string   `json:"repository"`
	Content    string   `json:"content"`
	FileScope  []string `json:"fileScope"`
}

// finishRequest is the body of a finish that names the pull request the run opened.
type finishRequest struct {
	PullRequestURL string `json:"pullRequestUrl"`
}

// failRequest is the body of a fail.
type failRequest struct {
	Reason string  `json:"reason"`
	Detail *string `json:"detail"`
}

// Next takes the next run queued for the calling agent; nil when none is queued (204).
func Next(c Caller) (*Run, error) {
	body, err := c.Get(runsPath + "/next")
	if err != nil {
		return nil, err
	}
	if len(body) == 0 {
		return nil, nil
	}
	run, err := parseData[Run](body, "run")
	if err != nil {
		return nil, err
	}
	return &run, nil
}

// Start starts the run in the session sessionID and returns its brief. The brief must serve a
// workflow, and its text must hash to the served SHA-256, so the session follows exactly the
// version the brief names and never falls back on a workflow file of its checkout.
func Start(c Caller, runID, sessionID, sessionURL string) (Brief, error) {
	req := startRequest{SessionID: sessionID}
	if sessionURL != "" {
		req.SessionURL = &sessionURL
	}
	body, err := c.Post(runPath(runID, "start"), req)
	if err != nil {
		return Brief{}, err
	}
	brief, err := parseData[Brief](body, "brief")
	if err != nil {
		return Brief{}, err
	}
	if brief.Workflow == nil {
		return Brief{}, fmt.Errorf("the brief of run %s serves no workflow, so there is no version to follow; do not work the run", runID)
	}
	if got := SHA256(brief.Workflow.Content); got != brief.Workflow.SHA256 {
		return Brief{}, fmt.Errorf("the served workflow %s version %d hashes to %s, not to the served %s; do not follow it",
			brief.Workflow.Name, brief.Workflow.VersionNumber, got, brief.Workflow.SHA256)
	}
	return brief, nil
}

// SubmitPlan stores a new plan version for the run.
func SubmitPlan(c Caller, runID, repository, content string, fileScope []string) (PlanVersion, error) {
	body, err := c.Post(runPath(runID, "plan"), planRequest{Repository: repository, Content: content, FileScope: fileScope})
	if err != nil {
		return PlanVersion{}, err
	}
	return parseData[PlanVersion](body, "plan version")
}

// Finish ends the run as done. An empty pullRequestURL sends no body.
func Finish(c Caller, runID, pullRequestURL string) (Run, error) {
	var payload any
	if pullRequestURL != "" {
		payload = finishRequest{PullRequestURL: pullRequestURL}
	}
	body, err := c.Post(runPath(runID, "finish"), payload)
	if err != nil {
		return Run{}, err
	}
	return parseData[Run](body, "run")
}

// Fail ends the run as failed with a reason code and an optional detail.
func Fail(c Caller, runID, reason, detail string) (Run, error) {
	req := failRequest{Reason: reason}
	if detail != "" {
		req.Detail = &detail
	}
	body, err := c.Post(runPath(runID, "fail"), req)
	if err != nil {
		return Run{}, err
	}
	return parseData[Run](body, "run")
}

// SHA256 is the lower-case hex SHA-256 of the UTF-8 text, as the API hashes workflow and plan
// texts.
func SHA256(text string) string {
	sum := sha256.Sum256([]byte(text))
	return hex.EncodeToString(sum[:])
}

func runPath(runID, action string) string {
	return runsPath + "/" + runID + "/" + action
}

// parseData reads the data of the API envelope; what names it in the error.
func parseData[T any](body []byte, what string) (T, error) {
	var resp client.APIResponse[T]
	if err := json.Unmarshal(body, &resp); err != nil {
		var zero T
		return zero, fmt.Errorf("failed to parse the %s: %w", what, err)
	}
	return resp.Data, nil
}
