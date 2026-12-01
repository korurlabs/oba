package agentrun

import (
	"fmt"
	"regexp"
	"slices"
	"strings"
)

const workflowsPath = "/kazan/agent-workflows"

// WorkflowNames are the workflows a run can be served, one per kind of run.
var WorkflowNames = []string{"agent-run-plan", "agent-run-build", "agent-run-fix"}

// sourceCommitPattern is a full commit SHA, which pins the published text to the commit it was
// reviewed in.
var sourceCommitPattern = regexp.MustCompile(`^[0-9a-f]{40}$`)

// publishRequest is the body of a publish.
type publishRequest struct {
	Name         string `json:"name"`
	Content      string `json:"content"`
	SourceCommit string `json:"sourceCommit"`
}

// CheckPublish refuses a name or commit the API would refuse, before the text is sent.
func CheckPublish(name, sourceCommit string) error {
	if !slices.Contains(WorkflowNames, name) {
		return fmt.Errorf("--name must be one of %s", strings.Join(WorkflowNames, ", "))
	}
	if !sourceCommitPattern.MatchString(sourceCommit) {
		return fmt.Errorf("--source-commit must be a full commit SHA of 40 lower-case hex characters")
	}
	return nil
}

// Publish publishes content as the new active version of the workflow name. The version the API
// stored must hash to the text that was sent, so the publisher knows the served text is theirs.
func Publish(c Caller, name, content, sourceCommit string) (WorkflowVersion, error) {
	body, err := c.Post(workflowsPath, publishRequest{Name: name, Content: content, SourceCommit: sourceCommit})
	if err != nil {
		return WorkflowVersion{}, err
	}
	version, err := parseData[WorkflowVersion](body, "workflow version")
	if err != nil {
		return WorkflowVersion{}, err
	}
	if want := SHA256(content); version.SHA256 != want {
		return WorkflowVersion{}, fmt.Errorf("the API stored %s version %d with sha256 %s, but the file hashes to %s",
			version.Name, version.VersionNumber, version.SHA256, want)
	}
	return version, nil
}

// ListWorkflows returns the active version of each published workflow.
func ListWorkflows(c Caller) ([]WorkflowVersion, error) {
	body, err := c.Get(workflowsPath)
	if err != nil {
		return nil, err
	}
	return parseData[[]WorkflowVersion](body, "workflow versions")
}
