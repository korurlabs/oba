package client

import (
	"context"
	"encoding/json"
	"net/http"
	"net/url"
)

// agentReviewsPath is where the reviewer agent's machine posts a review of a pull request; the
// machine token alone opens it, and Skills posts the review on GitHub as the reviewer account.
const agentReviewsPath = "/skills/delivery/agent-reviews"

// agentPlanReviewsPath is where the reviewer agent's machine reads a version of an agent's plan
// and decides it; the machine token alone opens it, and only for the configured reviewer agent.
const agentPlanReviewsPath = "/skills/delivery/agent-plan-reviews"

// agentChangeReviewsPath is where the reviewer agent's machine reads a proposed version of a Skills
// pack and decides it; the machine token alone opens it, and only for the configured reviewer agent.
const agentChangeReviewsPath = "/skills/delivery/agent-change-reviews"

// PostAgentReview sends payload as the review to post and returns the data of the answer as Skills
// sent it (see NextAgentRun). It is sent once: a second try could post the review twice.
func (c *Client) PostAgentReview(ctx context.Context, payload any) (json.RawMessage, error) {
	var data json.RawMessage
	return data, c.doJSON(ctx, http.MethodPost, agentReviewsPath, payload, &data)
}

// AgentPlanReview returns the version versionID of plan planID, with its ticket and the plan's
// review state, as Skills sent it (see NextAgentRun).
func (c *Client) AgentPlanReview(ctx context.Context, planID, versionID string) (json.RawMessage, error) {
	var data json.RawMessage
	path := agentPlanReviewsPath + "/" + url.PathEscape(planID) + "/versions/" + url.PathEscape(versionID)
	return data, c.doJSON(ctx, http.MethodGet, path, nil, &data)
}

// PostAgentPlanReview sends payload as the decision on a plan version and returns the data of the
// answer as Skills sent it (see NextAgentRun).
func (c *Client) PostAgentPlanReview(ctx context.Context, payload any) (json.RawMessage, error) {
	var data json.RawMessage
	return data, c.doJSON(ctx, http.MethodPost, agentPlanReviewsPath, payload, &data)
}

// AgentChangeReview returns the proposed pack version versionID, with its pack, its reason, its rule
// violations and its file diffs, as Skills sent it (see NextAgentRun).
func (c *Client) AgentChangeReview(ctx context.Context, versionID string) (json.RawMessage, error) {
	var data json.RawMessage
	return data, c.doJSON(ctx, http.MethodGet, agentChangeReviewsPath+"/"+url.PathEscape(versionID), nil, &data)
}

// PostAgentChangeReview sends payload as the decision on a proposed pack version and returns the
// data of the answer as Skills sent it (see NextAgentRun).
func (c *Client) PostAgentChangeReview(ctx context.Context, payload any) (json.RawMessage, error) {
	var data json.RawMessage
	return data, c.doJSON(ctx, http.MethodPost, agentChangeReviewsPath, payload, &data)
}
