package client

import (
	"context"
	"encoding/json"
	"net/http"
	"net/url"
)

// agentRunsPath is where an agent's machine works its runs; the machine token alone opens it.
const agentRunsPath = "/kaya/delivery/agent-runs"

// NextAgentRun takes the next run queued for the machine token's agent. It returns the data of
// the answer as Kaya sent it, nil when none is queued (204): the run commands print that data
// with --json, so a field this client does not know still reaches the session.
func (c *Client) NextAgentRun(ctx context.Context) (json.RawMessage, error) {
	const path = agentRunsPath + "/next"
	resp, raw, err := c.raw(ctx, path, nil, maxResponseBytes)
	if err != nil {
		return nil, err
	}
	if resp.StatusCode == http.StatusNoContent {
		return nil, nil
	}
	var data json.RawMessage
	return data, decodeData(resp, raw, path, &data)
}

// PushAllowance is Kaya's answer on whether an agent may push to a branch (AgentPushAllowanceResponse):
// Allowed, and how many of its MaxPushes the open agent pull request on that branch has used.
type PushAllowance struct {
	Allowed    bool `json:"allowed"`
	PushesUsed int  `json:"pushesUsed"`
	MaxPushes  int  `json:"maxPushes"`
}

// PushAllowance asks Kaya whether the machine token's agent may push to branch of repository
// (owner/name). Kaya allows a push to a branch without an open agent pull request, refuses one to
// another agent's, and otherwise allows it while the pull request has pushes left.
func (c *Client) PushAllowance(ctx context.Context, repository, branch string) (PushAllowance, error) {
	query := url.Values{"repository": {repository}, "branch": {branch}}
	var allowance PushAllowance
	return allowance, c.doJSON(ctx, http.MethodGet, agentRunsPath+"/push-allowance?"+query.Encode(), nil, &allowance)
}

// AgentRunAction sends action (start, plan, finish or fail) for the run, with payload as its JSON
// body (none when nil), and returns the data of the answer as Kaya sent it (see NextAgentRun).
func (c *Client) AgentRunAction(ctx context.Context, runID, action string, payload any) (json.RawMessage, error) {
	var data json.RawMessage
	return data, c.doJSON(ctx, http.MethodPost, agentRunsPath+"/"+url.PathEscape(runID)+"/"+action, payload, &data)
}
