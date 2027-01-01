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
	onTicket := ""
	if run.TicketID != "" {
		onTicket = " on ticket " + guardrail.OneLine(run.TicketID)
	}
	_, _ = fmt.Fprintf(out, "Run %s (%s)%s is %s.\n", guardrail.OneLine(run.ID), guardrail.OneLine(run.Kind),
		onTicket, guardrail.OneLine(run.State))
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
// workflow text and the material the run works from: the goal of a duty run with the latest journal
// entries and the refused and expired actions of its duty, or the ticket and plans of any other. The
// workflow printed is the one the checkout's verified release delivers (see ReleasedWorkflow), never
// the work tree's file.
func PrintBrief(out io.Writer, b Brief, workflow Workflow) error {
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	// A fact the brief leaves out, such as the repository and branch of a plan or duty run, is not printed.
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
	if b.Ticket != nil {
		fact("Ticket", b.Ticket.Key+" "+b.Ticket.Title)
	}
	fact("Repository", b.Repository)
	fact("Branch", b.Branch)
	fact("Workflow", workflow.Path+" of config release "+strconv.Itoa(workflow.ReleaseNumber))
	fact("Workflow SHA-256", workflow.SHA256)
	if err := w.Flush(); err != nil {
		return err
	}

	heading(out, fmt.Sprintf("Workflow %s of config release %d", workflow.Path, workflow.ReleaseNumber))
	block(out, indent, workflow.Content)
	if strings.TrimSpace(b.Goal) != "" {
		heading(out, "Goal")
		block(out, indent, b.Goal)
	}
	if b.Journal != nil {
		printJournal(out, *b.Journal)
	}
	if b.UnapprovedActions != nil {
		printUnapprovedActions(out, *b.UnapprovedActions)
	}
	if b.Ticket != nil {
		heading(out, "Ticket "+b.Ticket.Key)
		block(out, indent, b.Ticket.Title)
		if strings.TrimSpace(b.Ticket.Description) != "" {
			_, _ = fmt.Fprintln(out)
			block(out, indent, b.Ticket.Description)
		}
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
