package compliance

import (
	"encoding/json"
	"fmt"
	"io"
	"slices"
	"strconv"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// The review object's key for the risk version the review is based on.
const riskReviewVersionField = "version"

// The review object's key for the outcome, and the outcomes a recorded review may have.
const riskReviewOutcomeField = "outcome"

// RiskReviewOutcomes are the outcomes of a recorded review: a reassessment that changed the risk or
// found nothing to change. APPROVED and RESIDUAL_ACCEPTED are owner approvals, which a recorded
// review cannot give, since ISO/IEC 27001 6.1.3 f) gives them to the risk's owner alone.
var RiskReviewOutcomes = []string{"CHANGED", "NO_CHANGE"}

// reviewNoteRunes is the width of the note in the review history table; get --json has it whole.
const reviewNoteRunes = 60

// ReviewRisk checks the keys of obj against fields, reads the risk arg names as ResolveRisk does
// and records the review. Without a version in obj the version of that read is added and the
// object is sent re-encoded; with one, body, the text obj was parsed from, goes as it is, so that
// the API alone judges the values. A risk changed since the version sent is refused by the API
// and reported as a stale read.
func ReviewRisk(c *client.Client, fields []apidocs.Field, arg string, body json.RawMessage,
	obj map[string]json.RawMessage) (client.ComplianceRisk, error) {
	if err := apidocs.CheckKeys(obj, fields); err != nil {
		return client.ComplianceRisk{}, err
	}
	if err := checkReviewOutcome(obj); err != nil {
		return client.ComplianceRisk{}, err
	}
	current, err := ResolveRisk(c, arg)
	if err != nil {
		return client.ComplianceRisk{}, err
	}
	var req any = body
	if _, ok := obj[riskReviewVersionField]; !ok {
		obj[riskReviewVersionField] = json.RawMessage(strconv.FormatInt(current.Version, 10))
		req = obj
	}
	reviewed, err := c.ReviewComplianceRisk(current.ID, req)
	if err != nil {
		return client.ComplianceRisk{}, explainStale(err, current.Key)
	}
	return reviewed, nil
}

// checkReviewOutcome refuses, before any call, an outcome other than CHANGED or NO_CHANGE, and
// points an approval to risk approve. A missing outcome is left to the API, which names the field.
func checkReviewOutcome(obj map[string]json.RawMessage) error {
	raw, ok := obj[riskReviewOutcomeField]
	if !ok {
		return nil
	}
	var outcome string
	if json.Unmarshal(raw, &outcome) == nil && slices.Contains(RiskReviewOutcomes, outcome) {
		return nil
	}
	return fmt.Errorf("outcome %s is not a review outcome: use %s; only the risk's owner approves a risk or "+
		"accepts its residual risk, with 'oba kazan compliance risk approve'",
		guardrail.OneLine(string(raw)), strings.Join(RiskReviewOutcomes, " or "))
}

// RiskReviewItems is the review history of risk r, read with ResolveRisk, as the API sent each
// review: the --json result of review list, an empty array when there is none.
func RiskReviewItems(r client.ComplianceRisk) ([]json.RawMessage, error) {
	var detail struct {
		Reviews []json.RawMessage `json:"reviews"`
	}
	if err := json.Unmarshal(r.Raw, &detail); err != nil {
		return nil, fmt.Errorf("failed to read the reviews of risk %s: %w", guardrail.OneLine(r.Key), err)
	}
	if detail.Reviews == nil {
		return []json.RawMessage{}, nil
	}
	return detail.Reviews, nil
}

// PrintRiskReviewed reports a recorded review: the risk, its approval after the review and the
// date of its next review.
func PrintRiskReviewed(out io.Writer, r client.ComplianceRisk) {
	_, _ = fmt.Fprintf(out, "Reviewed risk %s: approval %s, next review %s\n", RiskLabel(r),
		guardrail.OneLine(r.Approval), orDash(r.NextReviewOn))
}

// PrintRiskReviews writes the review history, newest first as the API orders it, or "No reviews
// recorded." when there is none. The note is cut to one short line.
func PrintRiskReviews(out io.Writer, reviews []client.ComplianceRiskReview) error {
	if len(reviews) == 0 {
		_, _ = fmt.Fprintln(out, "No reviews recorded.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "REVIEWED\tOUTCOME\tREVIEWERS\tNEXT REVIEW\tNOTE")
	for _, rv := range reviews {
		names := make([]string, 0, len(rv.Reviewers))
		for _, p := range rv.Reviewers {
			names = append(names, guardrail.PersonName(p.FirstName, p.LastName, p.ID))
		}
		reviewers := "-"
		if len(names) > 0 {
			reviewers = strings.Join(names, ", ")
		}
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\t%s\n", guardrail.OneLine(rv.ReviewedOn), guardrail.OneLine(rv.Outcome),
			reviewers, guardrail.OneLine(rv.NextReviewOn), shortenNote(rv.Note))
	}
	return w.Flush()
}

// shortenNote puts a review note on one line and cuts it to reviewNoteRunes, ending a cut note
// with "...".
func shortenNote(note string) string {
	runes := []rune(guardrail.OneLine(note))
	if len(runes) <= reviewNoteRunes {
		return string(runes)
	}
	return string(runes[:reviewNoteRunes-3]) + "..."
}
