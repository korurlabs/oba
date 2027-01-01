// Package agentreview builds the oba kaya agent-review commands, with which the session of the
// reviewer agent posts its review of a pull request, decides an agent's plan, decides a proposed
// change to a Kaya pack and judges a proposed marketing action, as the agent's machine. The session
// holds no GitHub token: Kaya posts the review on GitHub as the reviewer account.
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
// code that is no longer the pull request. An approval ends with it too while the ticket of an agent's
// pull request has an open run, whose commits nobody has reviewed yet.
// A plan decision ends with it on a 409 with a plan code:
// a newer version came, or the plan was decided already. A change command ends with it on a 409
// with a config code: the pack version left review, or the pack moved on from the version it was
// proposed on. An action command ends with it on a 409 that says the action takes no verdict any
// more: it was judged, it expired or its duty is not active. It is the status the agent-run commands
// end with when a run cannot go on, so a session reads all of them the same way.
const exitReviewStale = 4

const postHelp = "Posts the review in --body-file, or on stdin with --body-file -, of pull request " +
	"--number of --repository, written for its head commit --head-sha. --event is APPROVE or " +
	"REQUEST_CHANGES: every review is a verdict, so COMMENT is refused, and a change the agent cannot " +
	"judge gets no review. Kaya posts it on GitHub as the reviewer account and refuses it unless " +
	"the caller is the reviewer agent, the repository is one it reviews, the pull request is open and its " +
	"head is still --head-sha, and the pull request's author is a member of the agent's organization, " +
	"whatever the event. The flags are checked before anything is sent, and the post is never retried, " +
	"since a second try could post the review twice. After a timeout the review may still be posted, so " +
	"check the pull request before you post again. It prints the review's link and, when Kaya reports it, " +
	"whether Kaya turned on auto-merge of the pull request after an APPROVE (auto-merge: ENABLED, " +
	"NOT_REQUESTED or FAILED); with --json the review as Kaya sent it. FAILED means that GitHub did not " +
	"turn auto-merge on, that Kaya could not judge the head, that an older auto-merge was not confirmed off " +
	"before the approval, or that a request for changes or a run crossed the approval or could not be ruled out. " +
	"After a REQUEST_CHANGES it means that its record or the turn-off of an older auto-merge failed. The pull request " +
	"may still merge or already be queued, so a person checks it. NOT_REQUESTED says nothing about the merge " +
	"queue: a pull request already in it stays there.\n\n" +
	machineHelp +
	"Exit codes: 0 posted; 4 the pull request moved on from --head-sha or closed (KAY_AGW_...), so review " +
	"its new head or stop, or an APPROVE came while the ticket of an agent's pull request has an open run " +
	"(KAY_AGW_016), so nothing is posted: stop; 2 not found; 3 refused; 1 any other error.\n\n" +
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

const changeShowHelp = "Prints the proposed pack version --version as indented JSON: its number, the pack, its status, " +
	"whether the change is executable, the proposer's reason, the proposer, the rule violations the release " +
	"validation finds and the diff of every file it changes. Kaya answers only the reviewer agent and only for a " +
	"version in review that the agent may decide. The flags are checked before anything is sent.\n\n" +
	machineHelp +
	"Exit codes: 0 printed; 4 the version is no longer in review or the pack moved on (KAY_CFG_...), so stop; " +
	"2 not found; 3 refused; 1 any other error.\n\n" +
	"  oba kaya agent-review change show --version <uuid>"

const changeDecideHelp = "Decides the proposed pack version --version. --submitted-at is the version's submittedAt " +
	"exactly as 'change show' printed it: a rejected version keeps its id when its proposer submits it again with " +
	"other content, so Kaya takes the decision only for the submit that was read and refuses it with KAY_CFG_017 " +
	"after a new submit. --event is APPROVE or REJECT: every decision is a verdict, so COMMENT is refused. --body-file, or stdin with --body-file -, holds the comment: REJECT needs one, " +
	"and APPROVE takes an empty or missing file as no comment. Kaya records the decision as a review of the version: " +
	"an approval releases it, a rejection sends it back to its proposer as a draft. It refuses the decision unless " +
	"the caller is the reviewer agent, the version is in review in the agent's organization, the change is not " +
	"executable and its proposer is an admin or owner of the organization who is not an agent. The flags are " +
	"checked before anything is sent, and the decision is never retried. It prints the recorded decision and the " +
	"version's status after it; with --json the decision as Kaya sent it.\n\n" +
	machineHelp +
	"Exit codes: 0 decided; 4 the version is no longer in review, was submitted again after the submit that was " +
	"read, or the pack moved on (KAY_CFG_...), so stop; 2 not found; 3 refused, such as a change the agent may not " +
	"decide; 1 any other error.\n\n" +
	"  oba kaya agent-review change decide --version <uuid> --submitted-at 2026-12-21T09:15:00.123456Z --event REJECT --body-file comment.md"

// NewCmd builds the oba kaya agent-review command with its subcommands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "agent-review",
		Short: "Post the reviewer agent's review of a pull request or decide an agent's plan, a pack change or a proposed action",
		Long: "The commands the reviewer agent's session works with: 'post' posts its review of a pull request, " +
			"'plan show' and 'plan decide' read and decide a version of an agent's plan, 'change show' and " +
			"'change decide' read and decide a proposed version of a Kaya pack, 'action show' and 'action decide' " +
			"read and judge a proposed marketing action of a duty.",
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

	cmd.AddCommand(postCmd, newPlanCmd(), newChangeCmd(), newActionCmd())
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

// newChangeCmd builds oba kaya agent-review change with its show and decide subcommands.
func newChangeCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "change",
		Short: "Read and decide a proposed version of a Kaya pack",
		Long:  "The commands the reviewer agent's session reads a proposed version of a Kaya pack with, 'show', and decides it with, 'decide'.",
	}

	var versionID string
	showCmd := &cobra.Command{
		Use:   "show",
		Short: "Print a proposed version of a Kaya pack",
		Long:  changeShowHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runChangeShow(cmd, versionID)
		},
	}
	showCmd.Flags().StringVar(&versionID, "version", "", "the proposed pack version's id (required)")

	var decision agentrun.ChangeDecisionRequest
	var bodyFile string
	decideCmd := &cobra.Command{
		Use:   "decide",
		Short: "Approve a proposed version of a Kaya pack or reject it",
		Long:  changeDecideHelp,
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runChangeDecide(cmd, decision, bodyFile)
		},
	}
	decideCmd.Flags().StringVar(&decision.VersionID, "version", "", "the proposed pack version's id (required)")
	decideCmd.Flags().StringVar(&decision.SubmittedAt, "submitted-at", "", "the version's submittedAt as 'change show' printed it, so the decision lands only on the content that was read (required)")
	decideCmd.Flags().StringVar(&decision.Decision, "event", "", "APPROVE or REJECT (required)")
	decideCmd.Flags().StringVar(&bodyFile, "body-file", "", "the file that holds the comment, or - for stdin (required for REJECT)")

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

func runChangeShow(cmd *cobra.Command, versionID string) error {
	versionID = strings.TrimSpace(versionID)
	if err := agentrun.CheckChangeVersion(versionID); err != nil {
		return err
	}
	api, err := agentrun.Connect(cmd.Context())
	if err != nil {
		return err
	}
	data, err := agentrun.ShowChangeReview(cmd.Context(), api, versionID)
	if err != nil {
		if !agentrun.IsChangeConflict(err) {
			return err
		}
		_, _ = fmt.Fprintln(cmd.ErrOrStderr(), "Error:", err)
		return &exitcode.Error{Code: exitReviewStale}
	}
	if err := jsonresult.Set(data); err != nil {
		return err
	}
	var indented bytes.Buffer
	if err := json.Indent(&indented, data, "", "  "); err != nil {
		return fmt.Errorf("failed to format the pack version: %w", err)
	}
	indented.WriteByte('\n')
	_, _ = cmd.OutOrStdout().Write(indented.Bytes())
	return nil
}

func runChangeDecide(cmd *cobra.Command, decision agentrun.ChangeDecisionRequest, bodyFile string) error {
	decision.VersionID = strings.TrimSpace(decision.VersionID)
	decision.SubmittedAt = strings.TrimSpace(decision.SubmittedAt)
	decision.Decision = strings.TrimSpace(decision.Decision)
	comment, err := readChangeComment(cmd, bodyFile)
	if err != nil {
		return err
	}
	decision.Comment = comment
	if err := decision.Check(); err != nil {
		return err
	}
	api, err := agentrun.Connect(cmd.Context())
	if err != nil {
		return err
	}
	recorded, data, err := agentrun.DecideChange(cmd.Context(), api, decision)
	if err != nil {
		if !agentrun.IsChangeConflict(err) {
			return err
		}
		_, _ = fmt.Fprintln(cmd.ErrOrStderr(), "Error:", err)
		return &exitcode.Error{Code: exitReviewStale}
	}
	if err := jsonresult.Set(data); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Pack version %s: %s, now %s (review %s)\n", guardrail.OneLine(recorded.VersionID),
		guardrail.OneLine(recorded.Decision), guardrail.OneLine(recorded.Status), guardrail.OneLine(recorded.ReviewID))
	return nil
}

// readChangeComment reads the comment of a change decision from bodyFile, and gives none when no
// file is named or the file is blank. ChangeDecisionRequest.Check then refuses a rejection without
// words, after the version and the event, so a wrong event is reported as a wrong event and not as
// a missing comment.
func readChangeComment(cmd *cobra.Command, bodyFile string) (string, error) {
	if strings.TrimSpace(bodyFile) == "" {
		return "", nil
	}
	comment, err := agentrun.ReadTextOrStdin("--body-file", bodyFile, cmd.InOrStdin(), agentrun.MaxChangeCommentLength)
	if errors.Is(err, agentrun.ErrBlankText) {
		return "", nil
	}
	return comment, err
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
