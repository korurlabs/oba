package agentrun

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"

	kayaclient "github.com/korurlabs/oba-cli/internal/apps/kaya/client"
	"github.com/korurlabs/oba-cli/internal/apps/kaya/delivery"
)

const (
	// ReasonWorkflowNotVerified is the reason a start fails its run with when ReleasedWorkflow
	// refuses the run's workflow.
	ReasonWorkflowNotVerified = "WORKFLOW_NOT_VERIFIED"
	// maxFailureDetailLength is the API's limit on the detail of a fail, in UTF-16 code units.
	maxFailureDetailLength = 2000
)

// ReleasedWorkflow reads the workflow at path, as the brief names it, from the active Kaya
// release of the working directory's checkout (see delivery.Deliverer.SignedText). The brief
// carries no workflow text and the work tree is not read, so neither the API nor a branch that
// tracks its own copy of the file hands a run other instructions than the signed release.
func ReleasedWorkflow(ctx context.Context, path string) (Workflow, error) {
	if path == "" {
		return Workflow{}, errors.New("the brief names no workflow")
	}
	checkout, err := delivery.CurrentCheckout()
	if err != nil {
		return Workflow{}, err
	}
	if checkout.Kind != delivery.Delivered {
		return Workflow{}, fmt.Errorf("no Kaya release is active here: %w", delivery.NotDelivered(checkout))
	}
	d, err := delivery.Open(ctx, checkout, false)
	if err != nil {
		return Workflow{}, err
	}
	text, number, err := d.SignedText(path)
	if err != nil {
		return Workflow{}, err
	}
	return Workflow{Path: path, ReleaseNumber: number, SHA256: SHA256(text), Content: text}, nil
}

// FailUnverified reports a started run as failed because ReleasedWorkflow refused its workflow,
// with the refusal as the detail, cut to the API's limit. A started run that is not reported
// stays running, and keeps its agent busy, until its deadline.
func FailUnverified(ctx context.Context, api *kayaclient.Client, runID string, refused error) (Run, error) {
	run, _, err := Fail(ctx, api, runID, ReasonWorkflowNotVerified, cut(refused.Error(), maxFailureDetailLength))
	return run, err
}

// WithWorkflow is the brief as Kaya sent it with the workflow added as "workflow", the --json
// output of a start. A "workflow" the API sent is replaced, so only the release's text is printed.
func WithWorkflow(data json.RawMessage, workflow Workflow) (json.RawMessage, error) {
	var fields map[string]json.RawMessage
	if err := json.Unmarshal(data, &fields); err != nil {
		return nil, fmt.Errorf("failed to parse the brief: %w", err)
	}
	encoded, err := json.Marshal(workflow)
	if err != nil {
		return nil, fmt.Errorf("failed to encode the workflow: %w", err)
	}
	fields["workflow"] = encoded
	return json.Marshal(fields)
}
