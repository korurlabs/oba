package agentrun

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"fmt"

	skillsclient "github.com/korurlabs/oba-cli/internal/apps/skills/client"
)

// startRequest is the body of a start: the cloud session that works the run, its link, and the
// number of the verified Skills release the run's workflow is read from, which Skills records on the
// run.
type startRequest struct {
	SessionID     string  `json:"sessionId"`
	SessionURL    *string `json:"sessionUrl"`
	ReleaseNumber *int    `json:"releaseNumber"`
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

// Each call below also returns the data of Skills' answer as Skills sent it, which the commands
// print with --json.

// Next takes the next run queued for the calling agent; nil when none is queued (204).
func Next(ctx context.Context, api *skillsclient.Client) (*Run, json.RawMessage, error) {
	data, err := api.NextAgentRun(ctx)
	if err != nil || data == nil {
		return nil, nil, refusal(err)
	}
	run, err := parseData[Run](data, "run")
	if err != nil {
		return nil, nil, err
	}
	return &run, data, nil
}

// Start starts the run in the session sessionID and returns its brief. releaseNumber is the
// checkout's verified Skills release (see ActiveReleaseNumber), nil when there is none. The brief
// names only the path of the workflow the run follows; ReleasedWorkflow reads its text.
func Start(ctx context.Context, api *skillsclient.Client, runID, sessionID, sessionURL string, releaseNumber *int) (Brief, json.RawMessage, error) {
	req := startRequest{SessionID: sessionID, ReleaseNumber: releaseNumber}
	if sessionURL != "" {
		req.SessionURL = &sessionURL
	}
	data, err := api.AgentRunAction(ctx, runID, "start", req)
	if err != nil {
		return Brief{}, nil, refusal(err)
	}
	brief, err := parseData[Brief](data, "brief")
	return brief, data, err
}

// SubmitPlan stores a new plan version for the run. A nil fileScope is sent as [], since the API
// takes an empty scope for a drill ticket but refuses a missing one.
func SubmitPlan(ctx context.Context, api *skillsclient.Client, runID, repository, content string, fileScope []string) (PlanVersion, json.RawMessage, error) {
	if fileScope == nil {
		fileScope = []string{}
	}
	data, err := api.AgentRunAction(ctx, runID, "plan", planRequest{Repository: repository, Content: content, FileScope: fileScope})
	if err != nil {
		return PlanVersion{}, nil, refusal(err)
	}
	plan, err := parseData[PlanVersion](data, "plan version")
	return plan, data, err
}

// Finish ends the run as done. An empty pullRequestURL sends no body.
func Finish(ctx context.Context, api *skillsclient.Client, runID, pullRequestURL string) (Run, json.RawMessage, error) {
	var payload any
	if pullRequestURL != "" {
		payload = finishRequest{PullRequestURL: pullRequestURL}
	}
	data, err := api.AgentRunAction(ctx, runID, "finish", payload)
	if err != nil {
		return Run{}, nil, refusal(err)
	}
	run, err := parseData[Run](data, "run")
	return run, data, err
}

// Fail ends the run as failed with a reason code and an optional detail.
func Fail(ctx context.Context, api *skillsclient.Client, runID, reason, detail string) (Run, json.RawMessage, error) {
	req := failRequest{Reason: reason}
	if detail != "" {
		req.Detail = &detail
	}
	data, err := api.AgentRunAction(ctx, runID, "fail", req)
	if err != nil {
		return Run{}, nil, refusal(err)
	}
	run, err := parseData[Run](data, "run")
	return run, data, err
}

// SHA256 is the lower-case hex SHA-256 of the UTF-8 text, as the API hashes workflow and plan
// texts.
func SHA256(text string) string {
	sum := sha256.Sum256([]byte(text))
	return hex.EncodeToString(sum[:])
}

// parseData decodes the data of Skills' answer; what names it in the error.
func parseData[T any](data json.RawMessage, what string) (T, error) {
	var value T
	if len(data) == 0 {
		return value, fmt.Errorf("the answer carries no %s", what)
	}
	if err := json.Unmarshal(data, &value); err != nil {
		return value, fmt.Errorf("failed to parse the %s: %w", what, err)
	}
	return value, nil
}
