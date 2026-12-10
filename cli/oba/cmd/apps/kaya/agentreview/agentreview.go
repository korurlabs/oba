// Package agentreview builds the oba kaya agent-review commands, with which the session of the
// reviewer agent posts its review of a pull request, as the agent's machine. The session holds no
// GitHub token: Kaya posts the review on GitHub as the reviewer account.
package agentreview

import (
	"errors"
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kaya/agentrun"
	"github.com/korurlabs/oba-cli/internal/apps/kaya/machine"
	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// exitReviewStale ends a post that the API refused with a 409 and an agent work code: the pull
// request moved on from the head the review was written for, or it closed, so the review is about
// code that is no longer the pull request. It is the status the agent-run commands end with when a
// run cannot go on, so a session reads both the same way.
const exitReviewStale = 4

const postHelp = "Posts the review in --body-file, or on stdin with --body-file -, of pull request " +
	"--number of --repository, written for its head commit --head-sha. --event is APPROVE or " +
	"REQUEST_CHANGES: every review is a verdict, so COMMENT is refused, and a change the agent cannot " +
	"judge gets no review. Kaya posts it on GitHub as the reviewer account and refuses it unless " +
	"the caller is the reviewer agent, the repository is one it reviews, the pull request is open and its " +
	"head is still --head-sha, and the pull request's author is a member of the agent's organization, " +
	"whatever the event. The flags are checked before anything is sent, and the post is never retried, " +
	"since a second try could post the review twice. It prints the review's link; with --json the review as Kaya " +
	"sent it.\n\n" +
	"The call acts as the agent's machine and sends its machine token: " + machine.EnvToken + ", else the " +
	"one in your Kagi personal environment. In a cloud session it carries no credential of its own: the " +
	"egress proxy adds the agent's machine token as the network secret for the Kaya host.\n\n" +
	"Exit codes: 0 posted; 4 the pull request moved on from --head-sha or closed (KAY_AGW_...), so review " +
	"its new head or stop; 2 not found; 3 refused; 1 any other error.\n\n" +
	"  oba kaya agent-review post --repository org/repo --number 12 --head-sha <sha> --event REQUEST_CHANGES --body-file review.md"

// NewCmd builds the oba kaya agent-review command with its subcommands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "agent-review",
		Short: "Post the reviewer agent's review of a pull request",
		Long:  "The command the reviewer agent's session posts its review of a pull request with: 'post'.",
	}

	var review agentrun.ReviewRequest
	var bodyFile string
	postCmd := &cobra.Command{
		Use:   "post",
		Short: "Post a review of a pull request on GitHub",
		Long:  postHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runPost(cmd, review, bodyFile)
		},
	}
	postCmd.Flags().StringVar(&review.Repository, "repository", "", "the pull request's repository, as owner/name (required)")
	postCmd.Flags().IntVar(&review.Number, "number", 0, "the pull request's number (required)")
	postCmd.Flags().StringVar(&review.HeadSHA, "head-sha", "", "the full SHA of the head commit the review was written for (required)")
	postCmd.Flags().StringVar(&review.Event, "event", "", "APPROVE or REQUEST_CHANGES (required)")
	postCmd.Flags().StringVar(&bodyFile, "body-file", "", "the file that holds the review's text, or - for stdin (required)")

	cmd.AddCommand(postCmd)
	return cmd
}

func runPost(cmd *cobra.Command, review agentrun.ReviewRequest, bodyFile string) error {
	review.Repository = strings.TrimSpace(review.Repository)
	review.HeadSHA = strings.TrimSpace(review.HeadSHA)
	review.Event = strings.TrimSpace(review.Event)
	if err := review.Check(); err != nil {
		return err
	}
	if strings.TrimSpace(bodyFile) == "" {
		return errors.New("--body-file is required")
	}
	body, err := agentrun.ReadTextOrStdin("--body-file", bodyFile, cmd.InOrStdin(), agentrun.MaxReviewBodyLength)
	if err != nil {
		return err
	}
	review.Body = body
	api, err := agentrun.Connect(cmd.Context())
	if err != nil {
		return err
	}
	posted, data, err := agentrun.PostReview(cmd.Context(), api, review)
	if err != nil {
		if !agentrun.IsConflict(err) {
			return err
		}
		_, _ = fmt.Fprintln(cmd.ErrOrStderr(), "Error:", err)
		return &exitcode.Error{Code: exitReviewStale}
	}
	if err := jsonresult.Set(data); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Review %d posted (%s): %s\n", posted.ReviewID,
		guardrail.OneLine(posted.State), guardrail.OneLine(posted.URL))
	return nil
}
