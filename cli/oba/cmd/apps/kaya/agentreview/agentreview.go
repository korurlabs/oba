// Package agentreview builds the oba kaya agent-review commands, with which the session of the
// reviewer agent posts its review of a pull request and decides an agent's plan, as the agent's
// machine. The session holds no GitHub token: Kaya posts the review on GitHub as the reviewer
// account.
package agentreview

import (
	"bytes"
	"encoding/json"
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
// code that is no longer the pull request. A plan decision ends with it on a 409 with a plan code:
// a newer version came, or the plan was decided already. It is the status the agent-run commands
// end with when a run cannot go on, so a session reads all of them the same way.
const exitReviewStale = 4

const postHelp = "Posts the review in --body-file, or on stdin with --body-file -, of pull request " +
	"--number of --repository, written for its head commit --head-sha. --event is APPROVE or " +
	"REQUEST_CHANGES: every review is a verdict, so COMMENT is refused, and a change the agent cannot " +
	"judge gets no review. Kaya posts it on GitHub as the reviewer account and refuses it unless " +
	"the caller is the reviewer agent, the repository is one it reviews, the pull request is open and its " +
	"head is still --head-sha, and the pull request's author is a member of the agent's organization, " +
	"whatever the event. The flags are checked before anything is sent, and the post is never retried, " +
	"since a second try could post the review twice. It prints the review's link and, when Kaya reports it, " +
	"whether Kaya turned on auto-merge of the pull request after an APPROVE (auto-merge: ENABLED, " +
	"NOT_REQUESTED or FAILED); with --json the review as Kaya sent it.\n\n" +
	machineHelp +
	"Exit codes: 0 posted; 4 the pull request moved on from --head-sha or closed (KAY_AGW_...), so review " +
	"its new head or stop; 2 not found; 3 refused; 1 any other error.\n\n" +
	"  oba kaya agent-review post --repository org/repo --number 12 --head-sha <sha> --event REQUEST_CHANGES --body-file review.md"

// machineHelp is the part of every help text on the credential the call sends.
const machineHelp = "The call acts as the agent's machine and sends its machine token: " + machine.EnvToken + ", else the " +
	"one in your Kagi personal environment. In a cloud session it carries no credential of its own: the " +
	"egress proxy adds the agent's machine token as the network secret for the Kaya host.\n\n"

const planShowHelp = "Prints the version --version of the agent's plan --plan as indented JSON: the plan's review state, " +
	"whether the version is the latest, the ticket, the repository and the version's full plan text. Kaya " +
	"answers only the reviewer agent and only for a plan whose repository it reviews. The flags are checked " +
	"before anything is sent.\n\n" +
	machineHelp +
	"Exit codes: 0 printed; 2 not found; 3 refused; 1 any other error.\n\n" +
	"  oba kaya agent-review plan show --plan <uuid> --version <uuid>"

const planDecideHelp = "Decides the version --version of the agent's plan --plan. --event is APPROVE or REQUEST_CHANGES: " +
	"every decision is a verdict, so COMMENT is refused. --body-file, or stdin with --body-file -, holds the " +
	"comment: REQUEST_CHANGES needs one, and APPROVE takes an empty or missing file as no comment. Kaya " +
	"records the decision as the plan's verdict and queues the agent's next run, and refuses it unless the " +
	"caller is the reviewer agent, the plan is an agent's plan of its organization that the caller did not " +
	"write, the plan's repository is on the reviewer's review list, the version is the latest and the plan " +
	"still waits for a decision. The flags are checked before anything is sent, and the decision is never " +
	"retried. It prints the recorded decision; with --json the " +
	"decision as Kaya sent it.\n\n" +
	machineHelp +
	"Exit codes: 0 decided; 4 a newer version came or the plan was decided already (KAY_PLN_... or " +
	"KAY_AGW_...), so stop; 2 not found; 3 refused; 1 any other error.\n\n" +
	"  oba kaya agent-review plan decide --plan <uuid> --version <uuid> --event REQUEST_CHANGES --body-file comment.md"

// NewCmd builds the oba kaya agent-review command with its subcommands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "agent-review",
		Short: "Post the reviewer agent's review of a pull request or decide an agent's plan",
		Long: "The commands the reviewer agent's session works with: 'post' posts its review of a pull request, " +
			"'plan show' and 'plan decide' read and decide a version of an agent's plan.",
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

	cmd.AddCommand(postCmd, newPlanCmd())
	return cmd
}

// newPlanCmd builds oba kaya agent-review plan with its show and decide subcommands.
func newPlanCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "plan",
		Short: "Read and decide a version of an agent's plan",
		Long:  "The commands the reviewer agent's session reads a version of an agent's plan with, 'show', and decides it with, 'decide'.",
	}

	var planID, versionID string
	showCmd := &cobra.Command{
		Use:   "show",
		Short: "Print a version of an agent's plan",
		Long:  planShowHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runPlanShow(cmd, planID, versionID)
		},
	}
	showCmd.Flags().StringVar(&planID, "plan", "", "the plan's id (required)")
	showCmd.Flags().StringVar(&versionID, "version", "", "the plan version's id (required)")

	var decision agentrun.PlanDecisionRequest
	var bodyFile string
	decideCmd := &cobra.Command{
		Use:   "decide",
		Short: "Approve a version of an agent's plan or send it back for changes",
		Long:  planDecideHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runPlanDecide(cmd, decision, bodyFile)
		},
	}
	decideCmd.Flags().StringVar(&decision.PlanID, "plan", "", "the plan's id (required)")
	decideCmd.Flags().StringVar(&decision.VersionID, "version", "", "the plan version's id, the latest (required)")
	decideCmd.Flags().StringVar(&decision.Decision, "event", "", "APPROVE or REQUEST_CHANGES (required)")
	decideCmd.Flags().StringVar(&bodyFile, "body-file", "", "the file that holds the comment, or - for stdin (required for REQUEST_CHANGES)")

	cmd.AddCommand(showCmd, decideCmd)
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
	line := fmt.Sprintf("Review %d posted (%s): %s", posted.ReviewID, guardrail.OneLine(posted.State), guardrail.OneLine(posted.URL))
	if posted.AutoMerge != "" {
		line += " auto-merge: " + guardrail.OneLine(posted.AutoMerge)
	}
	_, _ = fmt.Fprintln(cmd.OutOrStdout(), line)
	return nil
}

func runPlanShow(cmd *cobra.Command, planID, versionID string) error {
	planID = strings.TrimSpace(planID)
	versionID = strings.TrimSpace(versionID)
	if err := agentrun.CheckPlanVersion(planID, versionID); err != nil {
		return err
	}
	api, err := agentrun.Connect(cmd.Context())
	if err != nil {
		return err
	}
	data, err := agentrun.ShowPlanReview(cmd.Context(), api, planID, versionID)
	if err != nil {
		return err
	}
	if err := jsonresult.Set(data); err != nil {
		return err
	}
	var indented bytes.Buffer
	if err := json.Indent(&indented, data, "", "  "); err != nil {
		return fmt.Errorf("failed to format the plan version: %w", err)
	}
	indented.WriteByte('\n')
	_, _ = cmd.OutOrStdout().Write(indented.Bytes())
	return nil
}

func runPlanDecide(cmd *cobra.Command, decision agentrun.PlanDecisionRequest, bodyFile string) error {
	decision.PlanID = strings.TrimSpace(decision.PlanID)
	decision.VersionID = strings.TrimSpace(decision.VersionID)
	decision.Decision = strings.TrimSpace(decision.Decision)
	if err := decision.Check(); err != nil {
		return err
	}
	comment, err := readComment(cmd, decision.Decision, bodyFile)
	if err != nil {
		return err
	}
	decision.Comment = comment
	api, err := agentrun.Connect(cmd.Context())
	if err != nil {
		return err
	}
	recorded, data, err := agentrun.DecidePlan(cmd.Context(), api, decision)
	if err != nil {
		if !agentrun.IsPlanConflict(err) && !agentrun.IsConflict(err) {
			return err
		}
		_, _ = fmt.Fprintln(cmd.ErrOrStderr(), "Error:", err)
		return &exitcode.Error{Code: exitReviewStale}
	}
	if err := jsonresult.Set(data); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Plan %s version %s: %s (feedback %s)\n", guardrail.OneLine(recorded.PlanID),
		guardrail.OneLine(recorded.VersionID), guardrail.OneLine(recorded.Decision), guardrail.OneLine(recorded.FeedbackID))
	return nil
}

// readComment reads the comment of a plan decision from bodyFile. A request for changes says what
// to change, so only an approval may come without words; it then sends an empty comment.
func readComment(cmd *cobra.Command, decision, bodyFile string) (string, error) {
	if strings.TrimSpace(bodyFile) == "" {
		if decision == agentrun.PlanApprove {
			return "", nil
		}
		return "", errors.New("--body-file is required for " + decision)
	}
	comment, err := agentrun.ReadTextOrStdin("--body-file", bodyFile, cmd.InOrStdin(), agentrun.MaxPlanCommentLength)
	if errors.Is(err, agentrun.ErrBlankText) && decision == agentrun.PlanApprove {
		return "", nil
	}
	return comment, err
}
