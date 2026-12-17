package compliance

import (
	"errors"
	"fmt"
	"io"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// RiskApproval is the owner's approval of a risk as risk approve takes it: the day of the next
// review, typed as YYYY-MM-DD, and an optional note.
type RiskApproval struct {
	NextReview string
	Note       string
}

// Check refuses an approval without a next review day, or with one that is not a calendar day,
// before any call. The API judges the day itself: after today and at most 24 months later.
func (a RiskApproval) Check() (string, error) {
	if strings.TrimSpace(a.NextReview) == "" {
		return "", errors.New("--next-review is required: the day of the next review, as YYYY-MM-DD")
	}
	day, err := dates.ToAPIDate(a.NextReview)
	if err != nil {
		return "", fmt.Errorf("--next-review: %w", err)
	}
	return day, nil
}

// approvalRefusal is the API's refusal of an approval by someone who does not own the risk, worded
// for the user. It unwraps to the API error, so the exit status stays the one of every API error.
type approvalRefusal struct {
	message string
	err     *client.APIError
}

func (e *approvalRefusal) Error() string { return e.message }

func (e *approvalRefusal) Unwrap() error { return e.err }

// ApproveRisk records the owner's approval of the risk arg names, read as ResolveRisk does: it
// sends the version of that read, so that the owner approves the assessment as read. A caller who
// does not own the risk, and a risk changed since the read, are refused with a message that says
// why and how to go on.
func ApproveRisk(c *client.Client, arg string, a RiskApproval) (client.ComplianceRisk, error) {
	day, err := a.Check()
	if err != nil {
		return client.ComplianceRisk{}, err
	}
	current, err := ResolveRisk(c, arg)
	if err != nil {
		return client.ComplianceRisk{}, err
	}
	req := client.ComplianceRiskApprovalRequest{NextReviewOn: day, Note: optionalTrimmed(a.Note),
		Version: current.Version}
	approved, err := c.ApproveComplianceRisk(current.ID, req)
	if err != nil {
		return client.ComplianceRisk{}, explainApprovalRefusal(err, current)
	}
	return approved, nil
}

// explainApprovalRefusal words the API's refusal of an approval by anyone but the owner of risk r,
// and the stale-version refusal as explainStale does, adding that the approval is to be given
// again; any other error is returned as it is.
func explainApprovalRefusal(err error, r client.ComplianceRisk) error {
	var apiErr *client.APIError
	if errors.As(err, &apiErr) && apiErr.Code == client.CodeComplianceRiskNotOwner {
		owner := ownerName(r.Owner)
		if owner == "" {
			owner = "its owner"
		}
		return &approvalRefusal{err: apiErr, message: fmt.Sprintf("only the risk owner can approve risk %s, "+
			"and that is %s; an admin cannot approve for the owner", guardrail.OneLine(r.Key), owner)}
	}
	err = explainStale(err, r.Key)
	if isStale(err) {
		// The owner approves the assessment as read, so a change made meanwhile is read first.
		return fmt.Errorf("%w, check what changed and approve again", err)
	}
	return err
}

// PrintRiskApproved reports an approval: the risk, its approval with day and approver, and the
// day of its next review.
func PrintRiskApproved(out io.Writer, r client.ComplianceRisk) {
	_, _ = fmt.Fprintf(out, "Approved risk %s: %s on %s by %s, next review %s\n", RiskLabel(r),
		guardrail.OneLine(r.Approval), orDash(r.ApprovedOn), approverName(r.ApprovedBy), orDash(r.NextReviewOn))
}
