package agentrun

import (
	"context"
	"encoding/json"
	"errors"
	"regexp"
	"slices"
	"strings"

	skillsclient "github.com/korurlabs/oba-cli/internal/apps/skills/client"
)

// MaxReviewBodyLength is the API's limit on a review's body, in UTF-16 code units.
const MaxReviewBodyLength = 65_536

// ReviewEvents are the verdicts a reviewer agent can post, named as GitHub names them. GitHub's
// third event, COMMENT, gives no verdict, so the API refuses it and so does Check.
var ReviewEvents = []string{"APPROVE", "REQUEST_CHANGES"}

// headSHA is a full commit SHA as the API takes it: 40 lower-case hex characters.
var headSHA = regexp.MustCompile(`^[0-9a-f]{40}$`)

// ReviewRequest is the body of a review post. HeadSHA is the head the review was written for: the
// API refuses the review with a 409 when the pull request has moved on since.
type ReviewRequest struct {
	Repository string `json:"repository"`
	Number     int    `json:"number"`
	HeadSHA    string `json:"headSha"`
	Event      string `json:"event"`
	Body       string `json:"body"`
}

// Review is the review GitHub stored, as Skills answers a post (AgentReviewResponse). AutoMerge says
// whether Skills turned on auto-merge after an approval: ENABLED, NOT_REQUESTED or FAILED. FAILED can
// also mean that Skills could not judge the head, that an older auto-merge was not confirmed off
// before the approval, that a request for changes or a run crossed the approval or could not be
// ruled out, or, after a request for changes, that its record or the turn-off of an older auto-merge
// failed. The pull request may still merge or already be queued, so a person checks it.
// NOT_REQUESTED does not take a pull request out of the merge
// queue. An older Skills does not send AutoMerge, and then it is empty.
type Review struct {
	ReviewID  int64  `json:"reviewId"`
	State     string `json:"state"`
	URL       string `json:"url"`
	AutoMerge string `json:"autoMerge"`
}

// Check refuses a review the API would refuse for its repository, number, head or event, so a
// mistake costs no call. The body is checked when it is read (see ReadTextOrStdin).
func (r ReviewRequest) Check() error {
	switch {
	case r.Repository == "":
		return errors.New("--repository is required")
	case r.Number <= 0:
		return errors.New("--number must be the pull request's number, a positive whole number")
	case !headSHA.MatchString(r.HeadSHA):
		return errors.New("--head-sha must be the full commit SHA of the pull request's head: 40 lower-case hex characters")
	case !slices.Contains(ReviewEvents, r.Event):
		return errors.New("--event must be one of " + strings.Join(ReviewEvents, ", "))
	}
	return nil
}

// PostReview has Skills post the review on GitHub as the reviewer account, and returns the stored
// review with the data of Skills' answer, which the command prints with --json.
func PostReview(ctx context.Context, api *skillsclient.Client, review ReviewRequest) (Review, json.RawMessage, error) {
	data, err := api.PostAgentReview(ctx, review)
	if err != nil {
		return Review{}, nil, refusal(err)
	}
	posted, err := parseData[Review](data, "review")
	return posted, data, err
}
