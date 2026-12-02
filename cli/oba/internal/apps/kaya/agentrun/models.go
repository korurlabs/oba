// Package agentrun is the agent's side of a Kaya agent run, the session that plans, builds or
// fixes one ticket: it takes the next queued run, starts it and reads its brief, submits a plan,
// and finishes or fails the run, as the agent's machine. The brief names the path of the workflow
// a run follows, and its text is read from the checkout's verified Kaya release, never from the
// work tree, so a branch that changes or tracks its own copy cannot steer the run that works on it.
package agentrun

// Run is a run as the run endpoints answer it (AgentRunResponse). WorkflowPath is the workflow
// its kind follows, nil when it has none; ReleaseNumber is the Kaya release its start reported,
// nil until then.
type Run struct {
	ID            string  `json:"id"`
	TicketID      string  `json:"ticketId"`
	AgentUserID   string  `json:"agentUserId"`
	Kind          string  `json:"kind"`
	State         string  `json:"state"`
	WorkflowPath  *string `json:"workflowPath"`
	ReleaseNumber *int    `json:"releaseNumber"`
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
	WorkflowPath   string           `json:"workflowPath"`
	Ticket         Ticket           `json:"ticket"`
	Repository     string           `json:"repository"`
	Branch         string           `json:"branch"`
	ApprovedPlan   *PlanVersionRef  `json:"approvedPlan"`
	EarlierPlans   []PlanVersionRef `json:"earlierPlans"`
	ReviewComments []ReviewComment  `json:"reviewComments"`
	CIFailures     []CIFailure      `json:"ciFailures"`
	PullRequest    *PullRequest     `json:"pullRequest"`
}

// Workflow is the workflow a run follows, as the checkout's verified Kaya release delivers it
// (see ReleasedWorkflow). A start prints it with the brief, and adds it to the brief with --json.
type Workflow struct {
	Path          string `json:"path"`
	ReleaseNumber int    `json:"releaseNumber"`
	SHA256        string `json:"sha256"`
	Content       string `json:"content"`
}

// Ticket is the ticket a run works on.
type Ticket struct {
	ID          string `json:"id"`
	Key         string `json:"key"`
	Title       string `json:"title"`
	Description string `json:"description"`
	BoardID     string `json:"boardId"`
}

// PlanVersionRef is a plan version as the brief carries it. ReviewState is the review state of
// the ticket's plan (OPEN, APPROVED or CHANGES_REQUESTED) when this is its newest version, and
// empty for an older one; Feedback is everything reviewers gave on this version, oldest first.
type PlanVersionRef struct {
	VersionNumber int            `json:"versionNumber"`
	Repository    string         `json:"repository"`
	Content       string         `json:"content"`
	SHA256        string         `json:"sha256"`
	FileScope     []string       `json:"fileScope"`
	ReviewState   string         `json:"reviewState"`
	Feedback      []PlanFeedback `json:"feedback"`
}

// PlanFeedback is one APPROVE, REQUEST_CHANGES or COMMENT a reviewer gave on a plan version, with
// the lines and the text it quotes when it is anchored. Comment is empty for an APPROVE without
// words, and Reviewer.Name when the reviewer is no longer known.
type PlanFeedback struct {
	Decision  string   `json:"decision"`
	Reviewer  Reviewer `json:"reviewer"`
	Comment   string   `json:"comment"`
	LineStart *int     `json:"lineStart"`
	LineEnd   *int     `json:"lineEnd"`
	Quote     string   `json:"quote"`
}

// Reviewer is the user who gave a feedback, by display name.
type Reviewer struct {
	Name string `json:"name"`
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

// PlanVersion is a stored plan version (AgentPlanVersionResponse). ReviewState is the review
// state of the ticket's plan, which a new version opens again.
type PlanVersion struct {
	ID            string `json:"id"`
	VersionNumber int    `json:"versionNumber"`
	SHA256        string `json:"sha256"`
	ReviewState   string `json:"reviewState"`
}
