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
	_, _ = fmt.Fprintf(out, "Start it with: oba kazan agent-run start --id %s\n", guardrail.OneLine(run.ID))
}

// PrintRun prints the state a finish or fail left the run in.
func PrintRun(out io.Writer, run Run) {
	text := fmt.Sprintf("Run %s is %s", guardrail.OneLine(run.ID), guardrail.OneLine(run.State))
	if run.FailureReason != nil && *run.FailureReason != "" {
		text += " (" + guardrail.OneLine(*run.FailureReason) + ")"
	}
	_, _ = fmt.Fprintln(out, text+".")
}

// PrintPlanVersion prints the plan version a submit stored.
func PrintPlanVersion(out io.Writer, plan PlanVersion) {
	_, _ = fmt.Fprintf(out, "Plan version %d stored (%s), sha256 %s\n", plan.VersionNumber, guardrail.OneLine(plan.State), guardrail.OneLine(plan.SHA256))
}

// PrintBrief prints the brief of a started run: the facts the session acts on first, then the
// served workflow text and the material the run works from. The workflow printed is the one the
// API served for this run, never a file of the checkout.
func PrintBrief(out io.Writer, b Brief) error {
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	fact := func(label, value string) {
		_, _ = fmt.Fprintf(w, "%s:\t%s\n", label, guardrail.OneLine(value))
	}
	fact("Run", b.RunID)
	fact("Kind", b.Kind)
	fact("Deadline", b.DeadlineAt)
	fact("Agent", b.AgentName)
	fact("Owner", b.OwnerName)
	fact("Ticket", b.Ticket.Key+" "+b.Ticket.Title)
	fact("Repository", b.Repository)
	fact("Branch", b.Branch)
	if b.Workflow != nil {
		fact("Workflow", b.Workflow.Name+" version "+strconv.Itoa(b.Workflow.VersionNumber))
		fact("Workflow SHA-256", b.Workflow.SHA256)
	}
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

	if b.Workflow != nil {
		heading(out, fmt.Sprintf("Workflow %s version %d", b.Workflow.Name, b.Workflow.VersionNumber))
		block(out, indent, b.Workflow.Content)
	}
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
		heading(out, fmt.Sprintf("Earlier plan version %d (%s)", p.VersionNumber, p.State))
		plan(out, p)
	}
	if len(b.ReviewComments) > 0 {
		heading(out, "Review comments")
		for _, c := range b.ReviewComments {
			where := c.Path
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

// PrintWorkflowVersion prints the version a publish stored.
func PrintWorkflowVersion(out io.Writer, v WorkflowVersion) {
	_, _ = fmt.Fprintf(out, "Published %s version %d, sha256 %s\n", guardrail.OneLine(v.Name), v.VersionNumber, guardrail.OneLine(v.SHA256))
}

// PrintWorkflows prints the active version of each workflow as a table.
func PrintWorkflows(out io.Writer, versions []WorkflowVersion) error {
	if len(versions) == 0 {
		_, _ = fmt.Fprintln(out, "No workflow is published.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "NAME\tVERSION\tSHA256\tSOURCE COMMIT\tPUBLISHED BY\tPUBLISHED AT")
	for _, v := range versions {
		_, _ = fmt.Fprintf(w, "%s\t%d\t%s\t%s\t%s\t%s\n", guardrail.OneLine(v.Name), v.VersionNumber, guardrail.OneLine(v.SHA256),
			guardrail.OneLine(v.SourceCommit), publisher(v), guardrail.OneLine(v.PublishedAt))
	}
	return w.Flush()
}

func publisher(v WorkflowVersion) string {
	first, last, id := "", "", "-"
	if v.PublishedByFirstName != nil {
		first = *v.PublishedByFirstName
	}
	if v.PublishedByLastName != nil {
		last = *v.PublishedByLastName
	}
	if v.PublishedByID != nil {
		id = *v.PublishedByID
	}
	return guardrail.OneLine(guardrail.PersonName(first, last, id))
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
	if p.DecisionComment != nil && strings.TrimSpace(*p.DecisionComment) != "" {
		_, _ = fmt.Fprintf(out, "\n%sDecision comment:\n", indent)
		block(out, indent+indent, *p.DecisionComment)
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
