// Package agentrun is the agent's side of a Kazan agent run, the session that plans, builds or
// fixes one ticket: it takes the next queued run, starts it and reads its brief, submits a plan,
// and finishes or fails the run. It also publishes the workflow texts a run is served. The brief
// is the only source of the workflow a run follows; no workflow file of the checkout is read,
// so a change to one in a branch cannot steer the run that works on that branch.
package agentrun

// Run is a run as the run endpoints answer it (AgentRunResponse).
type Run struct {
	ID            string  `json:"id"`
	TicketID      string  `json:"ticketId"`
	AgentUserID   string  `json:"agentUserId"`
	Kind          string  `json:"kind"`
	State         string  `json:"state"`
	PlanID        *string `json:"planId"`
	SessionURL    *string `json:"sessionUrl"`
	FailureReason *string `json:"failureReason"`
	CreatedAt     string  `json:"createdAt"`
	StartedAt     *string `json:"startedAt"`
	DeadlineAt    *string `json:"deadlineAt"`
	FinishedAt    *string `json:"finishedAt"`
}

// Brief is everything a started run works from (AgentRunBriefResponse).
type Brief struct {
	RunID          string           `json:"runId"`
	Kind           string           `json:"kind"`
	DeadlineAt     string           `json:"deadlineAt"`
	AgentUserID    string           `json:"agentUserId"`
	AgentName      string           `json:"agentName"`
	OwnerName      string           `json:"ownerName"`
	Workflow       *Workflow        `json:"workflow"`
	Ticket         Ticket           `json:"ticket"`
	Repository     string           `json:"repository"`
	Branch         string           `json:"branch"`
	ApprovedPlan   *PlanVersionRef  `json:"approvedPlan"`
	EarlierPlans   []PlanVersionRef `json:"earlierPlans"`
	ReviewComments []ReviewComment  `json:"reviewComments"`
	CIFailures     []CIFailure      `json:"ciFailures"`
	PullRequest    *PullRequest     `json:"pullRequest"`
}

// Workflow is the published workflow version a run follows, with its full text.
type Workflow struct {
	Name          string `json:"name"`
	VersionNumber int    `json:"versionNumber"`
	Content       string `json:"content"`
	SHA256        string `json:"sha256"`
}

// Ticket is the ticket a run works on.
type Ticket struct {
	ID          string `json:"id"`
	Key         string `json:"key"`
	Title       string `json:"title"`
	Description string `json:"description"`
	BoardID     string `json:"boardId"`
}

// PlanVersionRef is a plan version as the brief carries it.
type PlanVersionRef struct {
	VersionNumber   int      `json:"versionNumber"`
	Repository      string   `json:"repository"`
	Content         string   `json:"content"`
	SHA256          string   `json:"sha256"`
	FileScope       []string `json:"fileScope"`
	State           string   `json:"state"`
	DecisionComment *string  `json:"decisionComment"`
}

// ReviewComment is a review comment on the pull request that a fix run answers.
type ReviewComment struct {
	ID          int64  `json:"id"`
	URL         string `json:"url"`
	AuthorLogin string `json:"authorLogin"`
	Path        string `json:"path"`
	Line        *int   `json:"line"`
	Body        string `json:"body"`
}

// CIFailure is a failed check of the pull request that a fix run repairs.
type CIFailure struct {
	WorkflowName string  `json:"workflowName"`
	JobName      *string `json:"jobName"`
	URL          string  `json:"url"`
	LogTail      *string `json:"logTail"`
}

// PullRequest is the pull request of a fix run. HeadSHA is the commit the run was queued for;
// the session checks out exactly that commit, so a push made after the run was queued is not
// silently built on.
type PullRequest struct {
	Repository string  `json:"repository"`
	Number     int     `json:"number"`
	URL        string  `json:"url"`
	HeadBranch string  `json:"headBranch"`
	HeadSHA    *string `json:"headSha"`
}

// PlanVersion is a stored plan version (AgentPlanVersionResponse).
type PlanVersion struct {
	ID            string `json:"id"`
	VersionNumber int    `json:"versionNumber"`
	SHA256        string `json:"sha256"`
	State         string `json:"state"`
}

// WorkflowVersion is a published workflow version without its text (AgentWorkflowVersionResponse).
type WorkflowVersion struct {
	ID                   string  `json:"id"`
	Name                 string  `json:"name"`
	VersionNumber        int     `json:"versionNumber"`
	SHA256               string  `json:"sha256"`
	SourceCommit         string  `json:"sourceCommit"`
	Active               bool    `json:"active"`
	PublishedAt          string  `json:"publishedAt"`
	PublishedByID        *string `json:"publishedById"`
	PublishedByFirstName *string `json:"publishedByFirstName"`
	PublishedByLastName  *string `json:"publishedByLastName"`
}
