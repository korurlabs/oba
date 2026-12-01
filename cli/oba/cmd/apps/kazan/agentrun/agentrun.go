// Package agentrun builds the oba kazan agent-run commands, with which the session of a Kazan
// agent takes, starts, plans, finishes and fails a run, and the oba kazan agent-workflow commands,
// with which an admin publishes the workflow texts the runs are served.
package agentrun

import (
	"errors"
	"fmt"
	"os"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/machine"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/agentrun"
	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

// exitRunStopped ends a run command that the API refused with a 409: the run is not in a state
// that allows the call (no longer queued, its ticket closed, the agent busy, no workflow
// published), so the session stops working on it instead of retrying.
const exitRunStopped = 4

const (
	cloudHelp = "In a cloud session the calls carry no credential of their own: the egress proxy of the " +
		"cloud environment adds the agent's token, so OBA_TOKEN is ignored there."
	exitHelp = "Exit codes: 0 done; 4 the API refused the call with 409 because the run cannot go on " +
		"(stop working on it); 2 not found; 3 refused; 1 any other error."
)

// NewCmd builds the oba kazan agent-run command with its subcommands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "agent-run",
		Short: "Take, start, plan, finish and fail the runs of a Kazan agent",
		Long: "The commands a Kazan agent's session works a run with: 'next' takes the next queued run, " +
			"'start' starts it and prints its brief, 'plan' submits a plan, 'finish' and 'fail' end it.\n\n" +
			"The brief carries the workflow text the run follows, as the API serves it for this run. No " +
			"workflow file of the checkout is read.\n\n" + cloudHelp + "\n\n" + exitHelp,
	}

	nextCmd := &cobra.Command{
		Use:   "next",
		Short: "Take the next run queued for this agent",
		Long: "Takes the next run queued for this agent and prints its id and kind. When none is queued it " +
			"prints 'No run is queued.' and exits 0; with --json it prints null.",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runNext(cmd)
		},
	}

	var startID, startSessionID, startSessionURL string
	startCmd := &cobra.Command{
		Use:   "start",
		Short: "Start a run and print its brief",
		Long: "Starts run --id in this session and prints its brief: the run's facts, the workflow text with " +
			"its version and SHA-256, the ticket, the plans, and for a fix run the pull request, its review " +
			"comments, its failed checks and the exact commit to check out.\n\n" +
			"The session is --session-id, else " + machine.EnvRemoteSessionID + ".\n\n" +
			"  oba kazan agent-run start --id <run>",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runStart(cmd, startID, startSessionID, startSessionURL)
		},
	}
	startCmd.Flags().StringVar(&startID, "id", "", "the run to start, from 'oba kazan agent-run next' (required)")
	startCmd.Flags().StringVar(&startSessionID, "session-id", "", "the session that works the run (default "+machine.EnvRemoteSessionID+")")
	startCmd.Flags().StringVar(&startSessionURL, "session-url", "", "the https link of the session, shown on the ticket")

	var planID, planFile, planRepository, planScopeFile string
	planCmd := &cobra.Command{
		Use:   "plan",
		Short: "Submit a plan for a run",
		Long: fmt.Sprintf("Submits the plan in --file for run --id, for the repository --repository, with the "+
			"repository paths the plan may change listed in --scope-file, one per line. A plan over %d "+
			"UTF-16 code units, or a scope of no path, over %d paths or with a path over %d UTF-16 code units, "+
			"is refused before it is sent. A character above U+FFFF counts as two code units, any other as "+
			"one, as the API counts them.\n\n"+
			"  oba kazan agent-run plan --id <run> --file plan.md --repository org/repo --scope-file scope.txt",
			agentrun.MaxPlanLength, agentrun.MaxScopeEntries, agentrun.MaxScopeEntryLength),
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runPlan(cmd, planID, planFile, planRepository, planScopeFile)
		},
	}
	planCmd.Flags().StringVar(&planID, "id", "", "the run (required)")
	planCmd.Flags().StringVar(&planFile, "file", "", "the file that holds the plan (required)")
	planCmd.Flags().StringVar(&planRepository, "repository", "", "the repository the plan changes, as owner/name (required)")
	planCmd.Flags().StringVar(&planScopeFile, "scope-file", "", "the file that lists the paths the plan may change, one per line (required)")

	var finishID, finishPRURL string
	finishCmd := &cobra.Command{
		Use:   "finish",
		Short: "End a run as done",
		Long:  "Ends run --id as done; a build run names the pull request it opened with --pr-url.",
		Args:  cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runFinish(cmd, finishID, finishPRURL)
		},
	}
	finishCmd.Flags().StringVar(&finishID, "id", "", "the run (required)")
	finishCmd.Flags().StringVar(&finishPRURL, "pr-url", "", "the pull request the run opened")

	var failID, failReason, failDetail string
	failCmd := &cobra.Command{
		Use:   "fail",
		Short: "End a run as failed",
		Long: "Ends run --id as failed with the reason code --reason, upper case such as NEEDS_INPUT, and an " +
			"optional --detail. A session that needs an answer from a person fails the run this way " +
			"instead of waiting for one.",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runFail(cmd, failID, failReason, failDetail)
		},
	}
	failCmd.Flags().StringVar(&failID, "id", "", "the run (required)")
	failCmd.Flags().StringVar(&failReason, "reason", "", "the reason code, such as NEEDS_INPUT (required)")
	failCmd.Flags().StringVar(&failDetail, "detail", "", "what went wrong, for the ticket's comment")

	cmd.AddCommand(nextCmd, startCmd, planCmd, finishCmd, failCmd)
	return cmd
}

// NewWorkflowCmd builds the oba kazan agent-workflow command with its subcommands.
func NewWorkflowCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "agent-workflow",
		Short: "Publish and list the workflows the agent runs are served",
		Long: "Publishes and lists the workflow texts the agent runs of the current organization follow, one " +
			"per kind of run: " + strings.Join(agentrun.WorkflowNames, ", ") + ". A run is served the " +
			"version that is active when it starts. Publishing takes an admin signed in with 'oba login'; " +
			"an agent is refused.",
	}

	var name, file, sourceCommit string
	publishCmd := &cobra.Command{
		Use:   "publish",
		Short: "Publish a new version of a workflow",
		Long: fmt.Sprintf("Publishes the text of --file, at most %d UTF-16 code units, as the new active version of "+
			"workflow --name, pinned to the full commit SHA --source-commit it was reviewed in.\n\n"+
			"  oba kazan agent-workflow publish --name agent-run-fix --file agent-run-fix.md --source-commit <sha>",
			agentrun.MaxWorkflowLength),
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runPublish(cmd, name, file, sourceCommit)
		},
	}
	publishCmd.Flags().StringVar(&name, "name", "", "the workflow: "+strings.Join(agentrun.WorkflowNames, ", ")+" (required)")
	publishCmd.Flags().StringVar(&file, "file", "", "the file that holds the workflow text (required)")
	publishCmd.Flags().StringVar(&sourceCommit, "source-commit", "", "the full commit SHA the text was reviewed in (required)")

	listCmd := &cobra.Command{
		Use:   "list",
		Short: "List the active version of each workflow",
		Long:  "Lists the active version of each published workflow: NAME, VERSION, SHA256, SOURCE COMMIT, PUBLISHED BY and PUBLISHED AT.",
		Args:  cobra.NoArgs,
		RunE:  runList,
	}

	cmd.AddCommand(publishCmd, listCmd)
	return cmd
}

func runNext(cmd *cobra.Command) error {
	c, err := agentrun.Connect(cmd.ErrOrStderr())
	if err != nil {
		return err
	}
	run, err := agentrun.Next(c)
	if err != nil {
		return stopOnConflict(cmd, err)
	}
	agentrun.PrintNext(cmd.OutOrStdout(), run)
	return nil
}

func runStart(cmd *cobra.Command, runID, sessionID, sessionURL string) error {
	runID, err := required("--id", runID)
	if err != nil {
		return err
	}
	sessionID = strings.TrimSpace(sessionID)
	if sessionID == "" {
		sessionID = strings.TrimSpace(os.Getenv(machine.EnvRemoteSessionID))
	}
	if sessionID == "" {
		return fmt.Errorf("--session-id is required when %s is not set", machine.EnvRemoteSessionID)
	}
	c, err := agentrun.Connect(cmd.ErrOrStderr())
	if err != nil {
		return err
	}
	brief, err := agentrun.Start(c, runID, sessionID, strings.TrimSpace(sessionURL))
	if err != nil {
		return stopOnConflict(cmd, err)
	}
	return agentrun.PrintBrief(cmd.OutOrStdout(), brief)
}

func runPlan(cmd *cobra.Command, runID, file, repository, scopeFile string) error {
	runID, err := required("--id", runID)
	if err != nil {
		return err
	}
	if _, err := required("--file", file); err != nil {
		return err
	}
	repository, err = required("--repository", repository)
	if err != nil {
		return err
	}
	if _, err := required("--scope-file", scopeFile); err != nil {
		return err
	}
	content, err := agentrun.ReadText("--file", file, agentrun.MaxPlanLength)
	if err != nil {
		return err
	}
	scope, err := agentrun.ReadScope(scopeFile)
	if err != nil {
		return err
	}
	c, err := agentrun.Connect(cmd.ErrOrStderr())
	if err != nil {
		return err
	}
	plan, err := agentrun.SubmitPlan(c, runID, repository, content, scope)
	if err != nil {
		return stopOnConflict(cmd, err)
	}
	agentrun.PrintPlanVersion(cmd.OutOrStdout(), plan)
	return nil
}

func runFinish(cmd *cobra.Command, runID, prURL string) error {
	runID, err := required("--id", runID)
	if err != nil {
		return err
	}
	c, err := agentrun.Connect(cmd.ErrOrStderr())
	if err != nil {
		return err
	}
	run, err := agentrun.Finish(c, runID, strings.TrimSpace(prURL))
	if err != nil {
		return stopOnConflict(cmd, err)
	}
	agentrun.PrintRun(cmd.OutOrStdout(), run)
	return nil
}

func runFail(cmd *cobra.Command, runID, reason, detail string) error {
	runID, err := required("--id", runID)
	if err != nil {
		return err
	}
	reason, err = required("--reason", reason)
	if err != nil {
		return err
	}
	c, err := agentrun.Connect(cmd.ErrOrStderr())
	if err != nil {
		return err
	}
	run, err := agentrun.Fail(c, runID, reason, strings.TrimSpace(detail))
	if err != nil {
		return stopOnConflict(cmd, err)
	}
	agentrun.PrintRun(cmd.OutOrStdout(), run)
	return nil
}

func runPublish(cmd *cobra.Command, name, file, sourceCommit string) error {
	name = strings.TrimSpace(name)
	sourceCommit = strings.TrimSpace(sourceCommit)
	if _, err := required("--file", file); err != nil {
		return err
	}
	if err := agentrun.CheckPublish(name, sourceCommit); err != nil {
		return err
	}
	content, err := agentrun.ReadText("--file", file, agentrun.MaxWorkflowLength)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	version, err := agentrun.Publish(c, name, content, sourceCommit)
	if err != nil {
		return err
	}
	agentrun.PrintWorkflowVersion(cmd.OutOrStdout(), version)
	return nil
}

func runList(cmd *cobra.Command, _ []string) error {
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	versions, err := agentrun.ListWorkflows(c)
	if err != nil {
		return err
	}
	return agentrun.PrintWorkflows(cmd.OutOrStdout(), versions)
}

// required returns the trimmed value of flag, or an error when it is empty.
func required(flag, value string) (string, error) {
	value = strings.TrimSpace(value)
	if value == "" {
		return "", errors.New(flag + " is required")
	}
	return value, nil
}

// stopOnConflict prints a 409 itself and ends the command with exitRunStopped, so a session can
// tell a run that cannot go on from a call that broke; any other error is returned as it is.
func stopOnConflict(cmd *cobra.Command, err error) error {
	if !agentrun.IsConflict(err) {
		return err
	}
	_, _ = fmt.Fprintln(cmd.ErrOrStderr(), "Error:", err)
	return &exitcode.Error{Code: exitRunStopped}
}
