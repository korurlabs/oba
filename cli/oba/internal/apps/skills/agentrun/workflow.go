package agentrun

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"

	skillsclient "github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
)

const (
	// ReasonWorkflowNotVerified is the reason a start fails its run with when ReleasedWorkflow
	// refuses the run's workflow.
	ReasonWorkflowNotVerified = "WORKFLOW_NOT_VERIFIED"
	// maxFailureDetailLength is the API's limit on the detail of a fail, in UTF-16 code units.
	maxFailureDetailLength = 2000
)

// ActiveReleaseNumber is the number of the verified active Skills release of the working
// directory's checkout, which a start reports to Skills before the brief names the run's workflow;
// nil when there is none. It refuses nothing: only a running run can be failed, so
// ReleasedWorkflow verifies the release again once the run has started and refuses it then.
func ActiveReleaseNumber(ctx context.Context) *int {
	d, err := openDelivery(ctx)
	if err != nil {
		// rule-10-no-op -- reason: ReleasedWorkflow opens the checkout again after the start, and the start fails the run with its error.
		return nil
	}
	active, _, err := d.ActiveRelease()
	if err != nil || active == nil {
		// rule-10-no-op -- reason: SignedText verifies the release again after the start, and the start fails the run with its error.
		return nil
	}
	number := active.Manifest.Number
	return &number
}

// ReleasedWorkflow reads the workflow at path, as the brief names it, from the active Skills
// release of the working directory's checkout (see delivery.Deliverer.SignedText). The brief
// carries no workflow text and the work tree is not read, so neither the API nor a branch that
// tracks its own copy of the file hands a run other instructions than the signed release.
// reported is the release number the start reported (see ActiveReleaseNumber); a workflow of
// another release is refused, so the run's record names the release its workflow came from.
func ReleasedWorkflow(ctx context.Context, path string, reported *int) (Workflow, error) {
	if path == "" {
		return Workflow{}, errors.New("the brief names no workflow")
	}
	d, err := openDelivery(ctx)
	if err != nil {
		return Workflow{}, err
	}
	text, number, err := d.SignedText(path)
	if err != nil {
		return Workflow{}, err
	}
	if reported == nil || *reported != number {
		return Workflow{}, fmt.Errorf("the active Skills release changed while the run started; release %d is active now", number)
	}
	return Workflow{Path: path, ReleaseNumber: number, SHA256: SHA256(text), Content: text}, nil
}

// openDelivery opens the Skills delivery of the working directory's checkout, from local files only.
func openDelivery(ctx context.Context) (*delivery.Deliverer, error) {
	checkout, err := delivery.CurrentCheckout()
	if err != nil {
		return nil, err
	}
	if checkout.Kind != delivery.Delivered {
		return nil, fmt.Errorf("no Skills release is active here: %w", delivery.NotDelivered(checkout))
	}
	return delivery.Open(ctx, checkout, false)
}

// FailStarted reports a started run as failed with reason because the start refused it, such as
// when ReleasedWorkflow refused its workflow, with the refusal as the detail, cut to the API's
// limit. A started run that is not reported stays running, and keeps its agent busy, until its
// deadline.
func FailStarted(ctx context.Context, api *skillsclient.Client, runID, reason string, refused error) (Run, error) {
	run, _, err := Fail(ctx, api, runID, reason, cut(refused.Error(), maxFailureDetailLength))
	return run, err
}

// WithWorkflow is the brief as Skills sent it with the workflow added as "workflow", the --json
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
