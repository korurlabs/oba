package hook

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"maps"
	"os"
	"path/filepath"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/korurlabs/oba-cli/internal/apps/skills/capture"
	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/install"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/sender"
)

// planGateFile holds, in a session's queue directory, what the plan gate showed of each plan text
// of the session, so that the next ExitPlanMode call of the same text waits for its verdict.
const planGateFile = "plan-gate.json"

var (
	// planGateWindow is how long a call waits for the verdict: a minute less than the hook's
	// timeout, so the gate still answers with the link before Claude Code cancels it.
	planGateWindow = time.Duration(install.PlanGateTimeout)*time.Second - time.Minute
	// planShowBound bounds the wait for the plan to reach Skills before its link is shown.
	planShowBound = 8 * time.Second
	// planSendPoll is how often the gate looks whether the plan reached Skills.
	planSendPoll = 250 * time.Millisecond
	// planPoll is how often the gate asks Skills for the verdict while it waits.
	planPoll = 3 * time.Second
	// planState reports whether the session's queue and Skills hold the plan; tests replace it.
	planState = sender.SessionPlanState
)

// errNotSkills is the gate's reason for a checkout Skills does not record, where no plan reaches Skills.
var errNotSkills = errors.New("this checkout is not on Skills' repository list, so the plan is not in Skills")

// gatedPlan is the Skills plan version the gate showed for one plan text.
type gatedPlan struct {
	PlanID  string `json:"planId"`
	PlanURL string `json:"planUrl"`
	Version int    `json:"version"`
	// Approved is set once Skills knows the version approved: by a reviewer, or by the terminal
	// approval the gate reported.
	Approved bool `json:"approved,omitempty"`
}

// gate is one call of the plan gate for one plan text of a session.
type gate struct {
	sessionID, plan, hash string
	path                  string
	state                 map[string]gatedPlan
	api                   *client.Client
	checkout              *delivery.Checkout
}

// planGate is oba skills hook plan-gate. Before ExitPlanMode it holds the plan for the review in
// Skills: the first call of a plan text denies with the link of the plan version in Skills, and tells
// Claude to call again at once; the next call waits for the verdict and allows on an approval,
// denies with the reviewer's text otherwise, and asks in the terminal when no verdict comes in
// time. After ExitPlanMode it tells Skills that the person approved the plan in the terminal. Every
// failure leaves the call to Claude Code's plan dialog, as without Skills.
func planGate(ctx context.Context, in hookInput, w, stderr io.Writer) error {
	// A cloud agent run has nobody at a terminal, and its plan is decided through the run's ticket.
	if machine.Cloud() {
		return nil
	}
	if in.Event == "PostToolUse" {
		err := terminalApproval(ctx, in, stderr)
		if err == nil || errors.Is(err, errNotSkills) {
			return nil
		}
		logProblem(stderr, "the approval in the terminal did not reach Skills: "+err.Error())

		// The plan already went ahead in the terminal, so only this message tells the person that Skills missed it.
		message := "Skills did not record the approval you gave in the terminal, so the plan stays unapproved in Skills: " + err.Error()
		return hookFailed(stderr, gateAnswer(w, "", "", message, nil))
	}
	plan, _ := in.ToolInput["plan"].(string)
	g, err := openGate(ctx, in, plan)
	if err != nil {
		return failOpen(w, stderr, err.Error())
	}
	if err := g.connect(ctx); err != nil {
		return failOpen(w, stderr, err.Error())
	}
	if entry, seen := g.state[g.hash]; seen {
		return g.wait(ctx, entry, in.ToolInput, w, stderr)
	}
	return g.show(ctx, w, stderr)
}

// openGate reads the gate's state of the session for the plan text of the event, in a checkout
// Skills records.
func openGate(ctx context.Context, in hookInput, plan string) (*gate, error) {
	if !delivery.ValidSessionID(in.SessionID) {
		return nil, errors.New("the event has no valid session id")
	}
	if strings.TrimSpace(plan) == "" {
		return nil, errors.New("the ExitPlanMode call carries no plan")
	}
	if utf8.RuneCountInString(plan) > capture.PlanContentLimit {
		return nil, fmt.Errorf("the plan has more than %d characters, more than Skills records", capture.PlanContentLimit)
	}
	checkout, err := hookCheckout(ctx, in)
	if err != nil {
		return nil, err
	}
	if checkout.Kind == delivery.NotSkills || checkout.Kind == delivery.NotRepository {
		return nil, errNotSkills
	}
	stateDir, err := capture.EnsureStateDir()
	if err != nil {
		return nil, err
	}
	g := &gate{
		sessionID: in.SessionID, plan: plan, hash: planHash(plan),
		path:  filepath.Join(capture.SessionDir(stateDir, in.SessionID), planGateFile),
		state: map[string]gatedPlan{}, checkout: checkout,
	}
	data, err := os.ReadFile(g.path)
	switch {
	case errors.Is(err, fs.ErrNotExist):
		return g, nil
	case err != nil:
		return nil, fmt.Errorf("read %s: %w", g.path, err)
	}
	if err := json.Unmarshal(data, &g.state); err != nil {
		return nil, fmt.Errorf("%s is damaged: %w", g.path, err)
	}
	return g, nil
}

// planHash names a plan text in the gate's state; the text itself stays in the session's queue.
func planHash(plan string) string {
	sum := sha256.Sum256([]byte(plan))
	return hex.EncodeToString(sum[:])
}

// connect finds the machine token the gate's calls to Skills carry.
func (g *gate) connect(ctx context.Context) error {
	m, err := delivery.ConnectMachine(ctx)
	if err != nil {
		return err
	}
	if m.API == nil {
		return fmt.Errorf("no machine token: %w", m.Err)
	}
	g.api = m.API
	return nil
}

func (g *gate) save(entry gatedPlan) error {
	g.state[g.hash] = entry
	data, err := json.Marshal(g.state)
	if err != nil {
		return fmt.Errorf("encode the plan gate state: %w", err)
	}
	if err := os.MkdirAll(filepath.Dir(g.path), 0o700); err != nil {
		return fmt.Errorf("create %s: %w", filepath.Dir(g.path), err)
	}
	if err := os.WriteFile(g.path, data, 0o600); err != nil {
		return fmt.Errorf("write %s: %w", g.path, err)
	}
	return nil
}

// find waits, for at most planShowBound, until Skills holds the plan text as the session's plan, and
// answers that plan with its latest version, which is then this text. The record hook queues the
// plan beside the gate, so the gate sends the session's queue itself once the plan is queued:
// sending before then could carry the event of the call without its plan. A plan Skills did not take
// in time is an error, so no older version's link is ever shown.
func (g *gate) find(ctx context.Context) (gatedPlan, error) {
	ctx, cancel := context.WithTimeout(ctx, planShowBound)
	defer cancel()
	late := fmt.Errorf("the plan did not show in Skills within %s", planShowBound)
	for {
		queued, sent, err := planState(g.sessionID, g.plan)
		if err != nil {
			return gatedPlan{}, err
		}
		switch {
		case sent:
			plans, err := g.api.SessionPlans(ctx, g.sessionID)
			if err != nil && ctx.Err() == nil {
				return gatedPlan{}, fmt.Errorf("read the session's plans in Skills: %w", err)
			}
			for _, plan := range plans {
				if plan.Kind == "SESSION" {
					return gatedPlan{PlanID: plan.PlanID, PlanURL: plan.PlanURL, Version: plan.LatestVersionNumber}, nil
				}
			}
		case queued:
			if err := flushQueue(ctx, g.sessionID); err != nil && ctx.Err() == nil {
				return gatedPlan{}, fmt.Errorf("the plan did not reach Skills: %w", err)
			}
		}
		select {
		case <-ctx.Done():
			return gatedPlan{}, late
		case <-time.After(planSendPoll):
		}
	}
}

// show is the first call of a plan text: it denies with the link of the plan's version in Skills
// and asks Claude to call again at once, which a deny reason that says "wait" would not do.
func (g *gate) show(ctx context.Context, w, stderr io.Writer) error {
	entry, err := g.find(ctx)
	if err != nil {
		return failOpen(w, stderr, err.Error())
	}

	// Without the state the next call would show the link again instead of waiting.
	if err := g.save(entry); err != nil {
		return failOpen(w, stderr, err.Error())
	}
	link := fmt.Sprintf("Plan v%d is in Skills for review: %s", entry.Version, entry.PlanURL)
	reason := link + ". Tell the user this link in one line, then call ExitPlanMode again right away: " +
		"that call waits until a reviewer approves or asks for changes in Skills."
	return hookFailed(stderr, gateAnswer(w, "deny", reason, link, nil))
}

// verdict is what Skills holds on the gated version: the reviewers' feedback on it, and the decision
// that ends the wait, empty while there is none. stop says why the version can get no verdict.
type verdict struct {
	decision string
	items    []client.PlanFeedback
	stop     string
}

// verdictOf reads the feedback on the version that no session has received, and the plan's
// review state. The last approval or request for changes decides; without one the review state
// does; feedback that only comments ends the wait too, because a member who may not approve can
// only comment.
func (g *gate) verdictOf(ctx context.Context, entry gatedPlan) (verdict, error) {
	pending, err := g.api.PendingFeedback(ctx, []string{g.sessionID})
	if err != nil {
		return verdict{}, fmt.Errorf("read the plan feedback in Skills: %w", err)
	}
	var v verdict
	for _, item := range pending {
		if item.PlanID != entry.PlanID || item.VersionNumber != entry.Version {
			continue
		}
		v.items = append(v.items, item)
		if item.Decision == client.DecisionApprove || item.Decision == client.DecisionRequestChanges {
			v.decision = item.Decision
		}
	}
	if v.decision != "" {
		return v, nil
	}
	plans, err := g.api.SessionPlans(ctx, g.sessionID)
	if err != nil {
		return verdict{}, fmt.Errorf("read the session's plans in Skills: %w", err)
	}
	for _, plan := range plans {
		if plan.PlanID != entry.PlanID {
			continue
		}
		switch {
		case plan.LatestVersionNumber != entry.Version:
			v.stop = fmt.Sprintf("Skills holds plan v%d now, not v%d", plan.LatestVersionNumber, entry.Version)
		case plan.ReviewState == client.ReviewApproved:
			v.decision = client.DecisionApprove
		case plan.ReviewState == client.ReviewChangesRequested:
			v.decision = client.DecisionRequestChanges
		case plan.ReviewState == client.ReviewClosed:
			v.stop = fmt.Sprintf("plan v%d was closed in Skills", entry.Version)
		}
	}
	if v.decision == "" && len(v.items) > 0 {
		v.decision = client.DecisionComment
	}
	return v, nil
}

// wait is a later call of a plan text whose link was shown: it reads the verdict every planPoll
// for planGateWindow. A refusal of Skills ends the wait without a decision; a call that did not get
// through is tried again at the next poll.
func (g *gate) wait(ctx context.Context, entry gatedPlan, input map[string]any, w, stderr io.Writer) error {
	ctx, cancel := context.WithTimeout(ctx, planGateWindow)
	defer cancel()
	for {
		v, err := g.verdictOf(ctx, entry)
		var refusal *client.APIError
		switch {
		case errors.As(err, &refusal) && refusal.Status < 500:
			return failOpen(w, stderr, err.Error())
		case err == nil && v.stop != "":
			return failOpen(w, stderr, v.stop)
		case err == nil && v.decision != "":
			return g.answer(ctx, entry, v, input, w, stderr)
		}
		if ctx.Err() != nil && errors.Is(err, ctx.Err()) {
			// The window ended during the call: no verdict, not a failure of Skills.
			err = nil
		}
		select {
		case <-ctx.Done():
			return g.noVerdict(entry, err, w, stderr)
		case <-time.After(planPoll):
		}
	}
}

// noVerdict ends a wait that saw no verdict: ask brings up the plan dialog, with the link.
func (g *gate) noVerdict(entry gatedPlan, lastErr error, w, stderr io.Writer) error {
	window := planGateWindow.Round(time.Second).String()
	if lastErr != nil {
		logProblem(stderr, fmt.Sprintf("no verdict on plan v%d within %s; the last call to Skills failed: %v", entry.Version, window, lastErr))
	}
	reason := fmt.Sprintf("Plan v%d waits for review in Skills: %s. No verdict came within %s; answer here.", entry.Version, entry.PlanURL, window)
	message := fmt.Sprintf("No verdict in Skills within %s on plan v%d: %s. The plan dialog decides.", window, entry.Version, entry.PlanURL)
	return hookFailed(stderr, gateAnswer(w, "ask", reason, message, nil))
}

// answer gives Claude the verdict: an approval allows ExitPlanMode with its input unchanged, since
// a plain allow still opens the plan dialog, and hands over what the reviewers wrote; anything
// else denies with their text. The feedback given is then acknowledged, so the session does not
// get it a second time.
func (g *gate) answer(ctx context.Context, entry gatedPlan, v verdict, input map[string]any, w, stderr io.Writer) error {
	lines := make([]string, 0, len(v.items))
	for _, item := range v.items {
		lines = append(lines, feedbackLine(item, g.sessionID))
	}
	text := strings.Join(lines, "\n")
	link := fmt.Sprintf("plan v%d (%s)", entry.Version, entry.PlanURL)
	var err error
	if v.decision == client.DecisionApprove {
		if saveErr := g.save(gatedPlan{PlanID: entry.PlanID, PlanURL: entry.PlanURL, Version: entry.Version, Approved: true}); saveErr != nil {
			// rule-10-no-op -- reason: the approval still holds; after the call the gate reports it to Skills once more,
			// which Skills takes as a repeat.
			logProblem(stderr, saveErr.Error())
		}
		reviewed := cut(strings.TrimSpace("Skills: "+link+" was approved.\n"+text), maxContext)
		err = gateAnswer(w, "allow", "Approved in Skills: "+link, "Plan approved in Skills: "+link,
			map[string]any{"updatedInput": input, "additionalContext": reviewed})
	} else {
		if text == "" {
			text = "A reviewer asked for changes."
		}
		reason := cut("Skills review of "+link+":\n"+text, maxContext-200) +
			"\nRevise the plan to address this feedback, then call ExitPlanMode again."
		err = gateAnswer(w, "deny", reason, "Changes asked in Skills on "+link, nil)
	}
	if err != nil {
		return hookFailed(stderr, err)
	}
	if len(v.items) == 0 {
		return nil
	}
	if g.checkout.Kind == delivery.Delivered {
		// An acknowledgement that does not reach Skills waits for oba skills watch, which also keeps the
		// feedback out of the session's inbox.
		return hookFailed(stderr, ackBranchFeedback(context.WithoutCancel(ctx), g.checkout, g.api, g.sessionID, v.items))
	}
	ids := make([]string, 0, len(v.items))
	for _, item := range v.items {
		ids = append(ids, item.ID)
	}
	ackCtx, cancel := context.WithTimeout(context.WithoutCancel(ctx), feedbackTimeout)
	defer cancel()
	if _, err := g.api.AckFeedback(ackCtx, g.sessionID, ids); err != nil {
		// rule-10-no-op -- reason: a checkout not cut over has no watcher to post the ids later, and there only this gate reads
		// the feedback again: on the same version, where it gives the same verdict.
		logProblem(stderr, "the plan feedback given to the session was not acknowledged in Skills: "+err.Error())
	}
	return nil
}

// terminalApproval runs after ExitPlanMode: unless the gate allowed the call on Skills' approval,
// the person approved the plan in the terminal, and Skills records that approval for the version.
// A call that failed carries its error text instead of the tool's answer, and approved nothing.
// An error means Skills did not record the approval.
func terminalApproval(ctx context.Context, in hookInput, stderr io.Writer) error {
	response, ok := in.ToolResponse.(map[string]any)
	if !ok {
		return nil
	}
	plan, _ := response["plan"].(string)
	if plan == "" {
		plan, _ = in.ToolInput["plan"].(string)
	}
	g, err := openGate(ctx, in, plan)
	if err != nil {
		return err
	}
	entry, seen := g.state[g.hash]
	if seen && entry.Approved {
		return nil
	}
	if err := g.connect(ctx); err != nil {
		return err
	}
	if !seen {
		// The gate never showed this plan, as when Skills was unreachable then; it may be in Skills now.
		if entry, err = g.find(ctx); err != nil {
			return err
		}
	}
	if _, err := g.api.ApproveFromSession(ctx, entry.PlanID, g.sessionID, entry.Version); err != nil {
		return fmt.Errorf("plan v%d (%s): %w", entry.Version, entry.PlanURL, err)
	}
	entry.Approved = true
	if err := g.save(entry); err != nil {
		// rule-10-no-op -- reason: Skills holds the approval; without the mark the next call of the plan reports it once
		// more, which Skills takes as a repeat.
		logProblem(stderr, err.Error())
	}
	return nil
}

// failOpen gives no decision, so Claude Code shows its plan dialog as it does without Skills, and
// says why: in the recorder log and to the person.
func failOpen(w, stderr io.Writer, reason string) error {
	message := "Skills plan review skipped, the plan dialog decides: " + reason
	logProblem(stderr, message)
	return hookFailed(stderr, gateAnswer(w, "", "", message, nil))
}

// logProblem adds line to the recorder log, or names it on stderr when the log does not take it.
func logProblem(stderr io.Writer, line string) {
	if err := capture.Log("plan gate: " + line); err != nil {
		_ = hookFailed(stderr, fmt.Errorf("%s (not logged: %w)", line, err))
	}
}

// gateAnswer writes the gate's answer for Claude Code: decision with its reason for Claude, the
// fields of extra beside them, and message for the person. An empty decision decides nothing.
func gateAnswer(w io.Writer, decision, reason, message string, extra map[string]any) error {
	answer := map[string]any{}
	if message != "" {
		answer["systemMessage"] = message
	}
	if decision != "" {
		output := map[string]any{"hookEventName": "PreToolUse", "permissionDecision": decision, "permissionDecisionReason": reason}
		maps.Copy(output, extra)
		answer["hookSpecificOutput"] = output
	}
	data, err := json.Marshal(answer)
	if err != nil {
		return fmt.Errorf("encode the plan gate's answer: %w", err)
	}
	_, err = fmt.Fprintln(w, string(data))
	return err
}
