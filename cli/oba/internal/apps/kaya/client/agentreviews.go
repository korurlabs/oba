package client

import (
	"context"
	"encoding/json"
	"net/http"
	"net/url"
)

// agentReviewsPath is where the reviewer agent's machine posts a review of a pull request; the
// machine token alone opens it, and Kaya posts the review on GitHub as the reviewer account.
const agentReviewsPath = "/kaya/delivery/agent-reviews"

// agentPlanReviewsPath is where the reviewer agent's machine reads a version of an agent's plan
// and decides it; the machine token alone opens it, and only for the configured reviewer agent.
const agentPlanReviewsPath = "/kaya/delivery/agent-plan-reviews"

// agentChangeReviewsPath is where the reviewer agent's machine reads a proposed version of a Kaya
// pack and decides it; the machine token alone opens it, and only for the configured reviewer agent.
const agentChangeReviewsPath = "/kaya/delivery/agent-change-reviews"

// dutyActionReviewsPath is where the reviewer agent's machine reads a proposed action of a duty and
// judges it; the machine token alone opens it, and only for the configured reviewer agent.
const dutyActionReviewsPath = "/kaya/delivery/duty-action-reviews"

// PostAgentReview sends payload as the review to post and returns the data of the answer as Kaya
// sent it (see NextAgentRun). It is sent once: a second try could post the review twice.
func (c *Client) PostAgentReview(ctx context.Context, payload any) (json.RawMessage, error) {
	var data json.RawMessage
	return data, c.doJSON(ctx, http.MethodPost, agentReviewsPath, payload, &data)
}

// AgentPlanReview returns the version versionID of plan planID, with its ticket and the plan's
// review state, as Kaya sent it (see NextAgentRun).
func (c *Client) AgentPlanReview(ctx context.Context, planID, versionID string) (json.RawMessage, error) {
	var data json.RawMessage
	path := agentPlanReviewsPath + "/" + url.PathEscape(planID) + "/versions/" + url.PathEscape(versionID)
	return data, c.doJSON(ctx, http.MethodGet, path, nil, &data)
}

// PostAgentPlanReview sends payload as the decision on a plan version and returns the data of the
// answer as Kaya sent it (see NextAgentRun).
func (c *Client) PostAgentPlanReview(ctx context.Context, payload any) (json.RawMessage, error) {
	var data json.RawMessage
	return data, c.doJSON(ctx, http.MethodPost, agentPlanReviewsPath, payload, &data)
}

// AgentChangeReview returns the proposed pack version versionID, with its pack, its reason, its rule
// violations and its file diffs, as Kaya sent it (see NextAgentRun).
func (c *Client) AgentChangeReview(ctx context.Context, versionID string) (json.RawMessage, error) {
	var data json.RawMessage
	return data, c.doJSON(ctx, http.MethodGet, agentChangeReviewsPath+"/"+url.PathEscape(versionID), nil, &data)
}

// PostAgentChangeReview sends payload as the decision on a proposed pack version and returns the
// data of the answer as Kaya sent it (see NextAgentRun).
func (c *Client) PostAgentChangeReview(ctx context.Context, payload any) (json.RawMessage, error) {
	var data json.RawMessage
	return data, c.doJSON(ctx, http.MethodPost, agentChangeReviewsPath, payload, &data)
}

// DutyActionReview returns the proposed action proposalID, with its duty, its times and its verdict,
// as Kaya sent it (see NextAgentRun).
func (c *Client) DutyActionReview(ctx context.Context, proposalID string) (json.RawMessage, error) {
	var data json.RawMessage
	return data, c.doJSON(ctx, http.MethodGet, dutyActionReviewsPath+"/"+url.PathEscape(proposalID), nil, &data)
}

// PostDutyActionVerdict sends payload as the verdict on the proposed action proposalID. It drops any
// data of the answer, so that a reason which the answer repeats cannot reach an output. It is sent
// once: a verdict is final, and a second try would be refused as already judged.
func (c *Client) PostDutyActionVerdict(ctx context.Context, proposalID string, payload any) error {
	path := dutyActionReviewsPath + "/" + url.PathEscape(proposalID) + "/verdicts"
	return c.doJSON(ctx, http.MethodPost, path, payload, nil)
}
