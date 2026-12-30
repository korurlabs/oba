package agentrun

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"slices"
	"strings"
	"time"

	skillsclient "github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// MaxChangeCommentLength is the API's limit on the comment of a change decision, in UTF-16 code
// units: the limit of every review comment on a pack version.
const MaxChangeCommentLength = 2_000

// ChangeApprove is the decision that approves a proposed pack version, the one decision that may
// come without a comment.
const ChangeApprove = "APPROVE"

// ChangeDecisions are the decisions a reviewer agent can give a proposed pack version, as the API
// names them. A human reviewer may also COMMENT, which leaves the version in review; the agent's
// decision is always a verdict.
var ChangeDecisions = []string{ChangeApprove, "REJECT"}

// changeCodePrefix starts every code of Skills' config. A 409 with one of them says the version no
// longer takes the decision: it left review, it was submitted again after the submit the agent
// read, or the pack moved on from the version it was proposed on.
const changeCodePrefix = "KAY_CFG_"

// ChangeDecisionRequest is the body of a change decision. SubmittedAt is the version's submittedAt
// as 'change show' printed it: a rejected version keeps its id when its proposer submits it again
// with other content, so Skills takes the decision only for the submit the agent read. Comment is
// required for REJECT, since it tells the proposer what to change, and may be empty for APPROVE.
type ChangeDecisionRequest struct {
	VersionID   string `json:"versionId"`
	SubmittedAt string `json:"submittedAt"`
	Decision    string `json:"decision"`
	Comment     string `json:"comment"`
}

// ChangeDecision is the decision Skills recorded, as it answers a decide
// (AgentChangeReviewDecisionResponse). Status is the version's status after the decision.
type ChangeDecision struct {
	VersionID string `json:"versionId"`
	Decision  string `json:"decision"`
	Status    string `json:"status"`
	ReviewID  string `json:"reviewId"`
}

// CheckChangeVersion refuses a version id that is not a UUID, so a mistake costs no call.
func CheckChangeVersion(versionID string) error {
	if !userinput.IsID(versionID) {
		return errors.New("--version must be the proposed pack version's id, a UUID")
	}
	return nil
}

// Check refuses a decision the API would refuse, so a mistake costs no call: a version id that is
// not a UUID, a submit time that is missing or not an RFC 3339 time, a decision other than APPROVE
// or REJECT, a REJECT without a comment, or a comment over MaxChangeCommentLength.
func (r ChangeDecisionRequest) Check() error {
	if err := CheckChangeVersion(r.VersionID); err != nil {
		return err
	}
	if _, err := time.Parse(time.RFC3339, r.SubmittedAt); err != nil {
		return errors.New("--submitted-at must be the version's submittedAt that 'change show' printed, an RFC 3339 time")
	}
	if !slices.Contains(ChangeDecisions, r.Decision) {
		return errors.New("--event must be one of " + strings.Join(ChangeDecisions, ", "))
	}
	if r.Decision != ChangeApprove && strings.TrimSpace(r.Comment) == "" {
		return errors.New("--body-file must hold a comment for " + r.Decision)
	}
	if n := length(r.Comment); n > MaxChangeCommentLength {
		return fmt.Errorf("--body-file: the comment has %d UTF-16 code units; the API takes at most %d", n, MaxChangeCommentLength)
	}
	return nil
}

// IsChangeConflict reports whether err is Skills' 409 with a config code (KAY_CFG_...): the version
// no longer takes the decision, so the session stops reviewing it instead of retrying.
func IsChangeConflict(err error) bool {
	var apiErr *client.APIError
	return errors.As(err, &apiErr) && apiErr.Status == http.StatusConflict && strings.HasPrefix(apiErr.Code, changeCodePrefix)
}

// ShowChangeReview returns the data of Skills' answer for the proposed pack version versionID: its
// number, pack, status, whether it is executable, its reason, proposer, rule violations and file
// diffs.
func ShowChangeReview(ctx context.Context, api *skillsclient.Client, versionID string) (json.RawMessage, error) {
	data, err := api.AgentChangeReview(ctx, versionID)
	if err != nil {
		return nil, refusal(err)
	}
	if len(data) == 0 {
		return nil, errors.New("the answer carries no pack version")
	}
	return data, nil
}

// DecideChange has Skills record the decision as a review of the proposed pack version, and returns
// the recorded decision with the data of Skills' answer, which the command prints with --json.
func DecideChange(ctx context.Context, api *skillsclient.Client, decision ChangeDecisionRequest) (ChangeDecision, json.RawMessage, error) {
	data, err := api.PostAgentChangeReview(ctx, decision)
	if err != nil {
		return ChangeDecision{}, nil, refusal(err)
	}
	recorded, err := parseData[ChangeDecision](data, "change decision")
	return recorded, data, err
}
