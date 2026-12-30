package client

import (
	"context"
	"encoding/json"
	"net/http"
	"net/url"
)

// agentRunsPath is where an agent's machine works its runs; the machine token alone opens it.
const agentRunsPath = "/skills/delivery/agent-runs"

// NextAgentRun takes the next run queued for the machine token's agent. It returns the data of
// the answer as Skills sent it, nil when none is queued (204): the run commands print that data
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

// PushAllowance is Skills' answer on whether an agent may push to a branch (AgentPushAllowanceResponse):
// Allowed, the Reason for it, one of the PushReason codes, and how many of its MaxPushes the open
// agent pull request on that branch has used.
type PushAllowance struct {
	Allowed    bool   `json:"allowed"`
	Reason     string `json:"reason"`
	PushesUsed int    `json:"pushesUsed"`
	MaxPushes  int    `json:"maxPushes"`
}

// The reasons of a push allowance. Skills allows a push for the first three and refuses it for the
// others.
const (
	// PushReasonNotAnAgent: the caller is a person's machine, not an agent.
	PushReasonNotAnAgent = "NOT_AN_AGENT"
	// PushReasonOwnRun: the branch is the head branch of a running run of this agent that has no
	// open pull request yet.
	PushReasonOwnRun = "OWN_RUN"
	// PushReasonOwnPullRequest: the branch is the head of an open pull request of this agent with
	// pushes left.
	PushReasonOwnPullRequest = "OWN_PULL_REQUEST"
	// PushReasonPushesUsed: that pull request used all its pushes.
	PushReasonPushesUsed = "PUSHES_USED"
	// PushReasonAgentConfiguration: that pull request changes agent configuration.
	PushReasonAgentConfiguration = "AGENT_CONFIGURATION"
	// PushReasonHeadNotChecked: GitHub reported a head of that pull request that Skills could not
	// check yet, or Skills has no approvals App to check heads with.
	PushReasonHeadNotChecked = "HEAD_NOT_CHECKED"
	// PushReasonOtherAgent: the branch is the head of another agent's open pull request, or of one
	// whose run Skills cannot find.
	PushReasonOtherAgent = "OTHER_AGENT"
	// PushReasonNotOwnBranch: any other branch.
	PushReasonNotOwnBranch = "NOT_OWN_BRANCH"
	// PushReasonNotTheRunSession: the branch is this agent's, but the push comes from another session
	// than the one of the run that owns it, such as a plan run's.
	PushReasonNotTheRunSession = "NOT_THE_RUN_SESSION"
)

// PushAllowance asks Skills whether the machine token's agent may push to branch of repository
// (owner/name). Skills allows a push only to a branch of the agent's own running run or open pull
// request with pushes left, and always for a person's machine; the answer's Reason says which.
// sessionID, sent only when not empty, lets Skills allow the push to the session of the run that owns
// the branch alone, since every session of an agent sends the same token.
func (c *Client) PushAllowance(ctx context.Context, repository, branch, sessionID string) (PushAllowance, error) {
	query := url.Values{"repository": {repository}, "branch": {branch}}
	if sessionID != "" {
		query.Set("sessionId", sessionID)
	}
	var allowance PushAllowance
	return allowance, c.doJSON(ctx, http.MethodGet, agentRunsPath+"/push-allowance?"+query.Encode(), nil, &allowance)
}

// AgentRunAction sends action (start, plan, journal, ticket-starts, finish or fail) for the run,
// with payload as its JSON body (none when nil), and returns the data of the answer as Skills sent it
// (see NextAgentRun), nil when the answer carries none.
func (c *Client) AgentRunAction(ctx context.Context, runID, action string, payload any) (json.RawMessage, error) {
	var data json.RawMessage
	return data, c.doJSON(ctx, http.MethodPost, agentRunsPath+"/"+url.PathEscape(runID)+"/"+action, payload, &data)
}
