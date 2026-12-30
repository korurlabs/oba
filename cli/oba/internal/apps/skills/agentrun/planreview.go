package agentrun

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"slices"
	"strings"

	skillsclient "github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// MaxPlanCommentLength is the API's limit on the comment of a plan decision, in UTF-16 code
// units: the limit of every comment on a plan.
const MaxPlanCommentLength = 4_000

// PlanApprove is the decision that approves a plan version, the one decision that may come
// without a comment.
const PlanApprove = "APPROVE"

// PlanDecisions are the decisions a reviewer agent can give a plan version, as the API names them.
var PlanDecisions = []string{PlanApprove, "REQUEST_CHANGES"}

// planCodePrefix starts every code of Skills' plans. A 409 with one of them says the plan no longer
// takes the decision: a newer version came, or the plan was decided already.
const planCodePrefix = "KAY_PLN_"

// PlanDecisionRequest is the body of a plan decision. Comment is required for REQUEST_CHANGES and
// may be empty for APPROVE.
type PlanDecisionRequest struct {
	PlanID    string `json:"planId"`
	VersionID string `json:"versionId"`
	Decision  string `json:"decision"`
	Comment   string `json:"comment"`
}

// PlanDecision is the decision Skills recorded, as it answers a decide
// (AgentPlanReviewDecisionResponse).
type PlanDecision struct {
	PlanID     string `json:"planId"`
	VersionID  string `json:"versionId"`
	Decision   string `json:"decision"`
	FeedbackID string `json:"feedbackId"`
}

// CheckPlanVersion refuses a plan or version id that is not a UUID, so a mistake costs no call.
func CheckPlanVersion(planID, versionID string) error {
	switch {
	case !userinput.IsID(planID):
		return errors.New("--plan must be the plan's id, a UUID")
	case !userinput.IsID(versionID):
		return errors.New("--version must be the plan version's id, a UUID")
	}
	return nil
}

// Check refuses a decision the API would refuse for its ids or its decision, so a mistake costs
// no call. The comment is checked when it is read (see ReadTextOrStdin).
func (r PlanDecisionRequest) Check() error {
	if err := CheckPlanVersion(r.PlanID, r.VersionID); err != nil {
		return err
	}
	if !slices.Contains(PlanDecisions, r.Decision) {
		return errors.New("--event must be one of " + strings.Join(PlanDecisions, ", "))
	}
	return nil
}

// IsPlanConflict reports whether err is Skills' 409 with a plan code (KAY_PLN_...): the version is
// no longer the one to decide, so the session stops reviewing it instead of retrying.
func IsPlanConflict(err error) bool {
	var apiErr *client.APIError
	return errors.As(err, &apiErr) && apiErr.Status == http.StatusConflict && strings.HasPrefix(apiErr.Code, planCodePrefix)
}

// ShowPlanReview returns the data of Skills' answer for the version versionID of plan planID: its
// text, its ticket and the plan's review state.
func ShowPlanReview(ctx context.Context, api *skillsclient.Client, planID, versionID string) (json.RawMessage, error) {
	data, err := api.AgentPlanReview(ctx, planID, versionID)
	if err != nil {
		return nil, refusal(err)
	}
	if len(data) == 0 {
		return nil, errors.New("the answer carries no plan version")
	}
	return data, nil
}

// DecidePlan has Skills record the decision as the plan's verdict, and returns the recorded decision
// with the data of Skills' answer, which the command prints with --json.
func DecidePlan(ctx context.Context, api *skillsclient.Client, decision PlanDecisionRequest) (PlanDecision, json.RawMessage, error) {
	data, err := api.PostAgentPlanReview(ctx, decision)
	if err != nil {
		return PlanDecision{}, nil, refusal(err)
	}
	recorded, err := parseData[PlanDecision](data, "plan decision")
	return recorded, data, err
}
