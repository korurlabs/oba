package client

import (
	"context"
	"encoding/json"
	"net/http"
)

// agentReviewsPath is where the reviewer agent's machine posts a review of a pull request; the
// machine token alone opens it, and Kaya posts the review on GitHub as the reviewer account.
const agentReviewsPath = "/kaya/delivery/agent-reviews"

// PostAgentReview sends payload as the review to post and returns the data of the answer as Kaya
// sent it (see NextAgentRun). It is sent once: a second try could post the review twice.
func (c *Client) PostAgentReview(ctx context.Context, payload any) (json.RawMessage, error) {
	var data json.RawMessage
	return data, c.doJSON(ctx, http.MethodPost, agentReviewsPath, payload, &data)
}
