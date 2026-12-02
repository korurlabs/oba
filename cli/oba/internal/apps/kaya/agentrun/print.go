package agentrun

import (
	"fmt"
	"io"
	"strconv"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// indent is put before every line of served text. Section headings start at the margin, so no
// line of a ticket, plan or comment can pass for a heading of the brief.
const indent = "  "

// PrintNext prints the run Next took, or that none is queued.
func PrintNext(out io.Writer, run *Run) {
	if run == nil {
		_, _ = fmt.Fprintln(out, "No run is queued.")
		return
	}
	_, _ = fmt.Fprintf(out, "Run %s (%s) on ticket %s is %s.\n", guardrail.OneLine(run.ID), guardrail.OneLine(run.Kind),
		guardrail.OneLine(run.TicketID), guardrail.OneLine(run.State))
	printWorkflow(out, *run)
	_, _ = fmt.Fprintf(out, "Start it with: oba kaya agent-run start --id %s\n", guardrail.OneLine(run.ID))
}

// PrintRun prints the state a finish or fail left the run in.
func PrintRun(out io.Writer, run Run) {
	text := fmt.Sprintf("Run %s is %s", guardrail.OneLine(run.ID), guardrail.OneLine(run.State))
	if run.FailureReason != nil && *run.FailureReason != "" {
		text += " (" + guardrail.OneLine(*run.FailureReason) + ")"
	}
	_, _ = fmt.Fprintln(out, text+".")
	printWorkflow(out, run)
}

// printWorkflow prints the workflow a run follows and the Kaya release its start reported, each
// only when Kaya has it: a run that has not started has no release yet.
func printWorkflow(out io.Writer, run Run) {
	if run.WorkflowPath != nil && *run.WorkflowPath != "" {
		_, _ = fmt.Fprintf(out, "Workflow: %s\n", guardrail.OneLine(*run.WorkflowPath))
	}
	if run.ReleaseNumber != nil {
		_, _ = fmt.Fprintf(out, "Config release: %d\n", *run.ReleaseNumber)
	}
}

// PrintPlanVersion prints the plan version a submit stored, and the plan's review state.
func PrintPlanVersion(out io.Writer, plan PlanVersion) {
	text := fmt.Sprintf("Plan version %d stored", plan.VersionNumber)
	if plan.ReviewState != "" {
		text += " (review " + guardrail.OneLine(plan.ReviewState) + ")"
	}
	_, _ = fmt.Fprintf(out, "%s, sha256 %s\n", text, guardrail.OneLine(plan.SHA256))
}

// PrintBrief prints the brief of a started run: the facts the session acts on first, then the
// workflow text and the material the run works from. The workflow printed is the one the
// checkout's verified release delivers (see ReleasedWorkflow), never the work tree's file.
func PrintBrief(out io.Writer, b Brief, workflow Workflow) error {
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	// A fact the brief leaves out, such as the repository and branch of a plan run, is not printed.
	fact := func(label, value string) {
		if strings.TrimSpace(value) != "" {
			_, _ = fmt.Fprintf(w, "%s:\t%s\n", label, guardrail.OneLine(value))
		}
	}
	fact("Run", b.RunID)
	fact("Kind", b.Kind)
	fact("Deadline", b.DeadlineAt)
	fact("Agent", b.AgentName)
	fact("Owner", b.OwnerName)
	fact("Ticket", b.Ticket.Key+" "+b.Ticket.Title)
	fact("Repository", b.Repository)
	fact("Branch", b.Branch)
	fact("Workflow", workflow.Path+" of config release "+strconv.Itoa(workflow.ReleaseNumber))
	fact("Workflow SHA-256", workflow.SHA256)
	headSHA := ""
	if pr := b.PullRequest; pr != nil {
		fact("Pull request", fmt.Sprintf("%s #%d (%s, branch %s)", pr.Repository, pr.Number, pr.URL, pr.HeadBranch))
		if pr.HeadSHA != nil && *pr.HeadSHA != "" {
			headSHA = guardrail.OneLine(*pr.HeadSHA)
			fact("Head commit", headSHA)
		}
	}
	if err := w.Flush(); err != nil {
		return err
	}
	if headSHA != "" {
		_, _ = fmt.Fprintf(out, "Check out exactly commit %s before you change anything.\n", headSHA)
	}

	heading(out, fmt.Sprintf("Workflow %s of config release %d", workflow.Path, workflow.ReleaseNumber))
	block(out, indent, workflow.Content)
	heading(out, "Ticket "+b.Ticket.Key)
	block(out, indent, b.Ticket.Title)
	if strings.TrimSpace(b.Ticket.Description) != "" {
		_, _ = fmt.Fprintln(out)
		block(out, indent, b.Ticket.Description)
	}
	if b.ApprovedPlan != nil {
		heading(out, fmt.Sprintf("Approved plan version %d", b.ApprovedPlan.VersionNumber))
		plan(out, *b.ApprovedPlan)
	}
	for _, p := range b.EarlierPlans {
		title := fmt.Sprintf("Earlier plan version %d", p.VersionNumber)
		if p.ReviewState != "" {
			title += " (review " + p.ReviewState + ")"
		}
		heading(out, title)
		plan(out, p)
	}
	if len(b.ReviewComments) > 0 {
		heading(out, "Review comments")
		for _, c := range b.ReviewComments {
			where := c.Path
			if where == "" {
				where = "the pull request"
			}
			if c.Line != nil {
				where += ":" + strconv.Itoa(*c.Line)
			}
			_, _ = fmt.Fprintf(out, "%s- %s by %s (%s)\n", indent, guardrail.OneLine(where), guardrail.OneLine(c.AuthorLogin), guardrail.OneLine(c.URL))
			block(out, indent+indent, c.Body)
		}
	}
	if len(b.CIFailures) > 0 {
		heading(out, "CI failures")
		for _, f := range b.CIFailures {
			name := f.WorkflowName
			if f.JobName != nil && *f.JobName != "" {
				name += " / " + *f.JobName
			}
			_, _ = fmt.Fprintf(out, "%s- %s (%s)\n", indent, guardrail.OneLine(name), guardrail.OneLine(f.URL))
			if f.LogTail != nil {
				block(out, indent+indent, *f.LogTail)
			}
		}
	}
	return nil
}

func plan(out io.Writer, p PlanVersionRef) {
	_, _ = fmt.Fprintf(out, "%sRepository: %s, sha256 %s\n", indent, guardrail.OneLine(p.Repository), guardrail.OneLine(p.SHA256))
	if len(p.FileScope) > 0 {
		_, _ = fmt.Fprintf(out, "%sFiles in scope:\n", indent)
		for _, path := range p.FileScope {
			_, _ = fmt.Fprintf(out, "%s%s%s\n", indent, indent, guardrail.OneLine(path))
		}
	}
	_, _ = fmt.Fprintln(out)
	block(out, indent, p.Content)
	if len(p.Feedback) == 0 {
		return
	}
	_, _ = fmt.Fprintf(out, "\n%sFeedback, oldest first:\n", indent)
	for _, f := range p.Feedback {
		line := f.Decision
		if f.Reviewer.Name != "" {
			line += " by " + f.Reviewer.Name
		}
		if anchor := lines(f.LineStart, f.LineEnd); anchor != "" {
			line += " on " + anchor
		}
		_, _ = fmt.Fprintf(out, "%s- %s\n", indent, guardrail.OneLine(line))
		if strings.TrimSpace(f.Quote) != "" {
			block(out, indent+indent+"> ", f.Quote)
		}
		if strings.TrimSpace(f.Comment) != "" {
			block(out, indent+indent, f.Comment)
		}
	}
}

// lines names the plan lines a feedback is anchored to, empty when it is on the whole version.
func lines(start, end *int) string {
	switch {
	case start == nil && end == nil:
		return ""
	case start == nil:
		return "line " + strconv.Itoa(*end)
	case end == nil || *end == *start:
		return "line " + strconv.Itoa(*start)
	default:
		return fmt.Sprintf("lines %d-%d", *start, *end)
	}
}

// heading starts a section of the brief, after a blank line.
func heading(out io.Writer, title string) {
	_, _ = fmt.Fprintf(out, "\n== %s ==\n", guardrail.OneLine(title))
}

// block prints served text sanitized, every line behind prefix.
func block(out io.Writer, prefix, text string) {
	clean := strings.TrimRight(guardrail.Sanitize(text), "\n")
	for _, line := range strings.Split(clean, "\n") {
		if line == "" {
			_, _ = fmt.Fprintln(out)
			continue
		}
		_, _ = fmt.Fprintf(out, "%s%s\n", prefix, line)
	}
}
