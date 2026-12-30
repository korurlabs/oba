// Package hook is oba skills hook: the Claude Code hooks of config delivery (session-start,
// session-end, pre-tool-use, post-tool-use, user-prompt-submit) and of the recorder (record).
// Skills' managed settings drop-in registers all of them with the absolute path of oba; oba skills
// install --managed renders it.
package hook

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/install"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/seed"
	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
)

const (
	// maxHookInput bounds the event a hook reads; a Write of a large file carries its content.
	maxHookInput = 64 << 20
	// maxContext is the most a hook may add to the session's context.
	maxContext = 10000
	// feedbackTimeout bounds the session start's call for the plan feedback a session that ended
	// on the branch left: past it the session starts without that feedback, which stays pending.
	feedbackTimeout = 2 * time.Second
	// inboxLockTimeout bounds a hook's wait for the watcher's short hold of the inbox.
	inboxLockTimeout = time.Second
	// minFeedbackContext is the least room a cut feedback item is still given in.
	minFeedbackContext = 1000
	// proposeMessage answers an edit of a delivered path. A session agent cannot edit the path in
	// place, so it names the --from route that proposes the file without touching the checkout.
	proposeMessage = "Skills delivers this file; change it through Skills. Write the new version to the same " +
		"relative path below a scratch directory and run `oba skills propose --reason \"<why>\" --from <scratch dir> <path>` " +
		"(`oba skills propose --reason \"<why>\" --remove <path>` removes it). The change applies once it is approved and released."
	// userLauncher is the user-level launcher hook of korurlabs/agents that already runs the
	// checkout's dispatcher in every session. The value is the file name its machine installer
	// gives the launcher copy in the user settings, so it must match that name, not the org.
	userLauncher = "senseylabs-agents-guards"
)

// lessonsTimeout bounds the session start's read of the checkout's lessons, every page and every
// fresh start of it included: past it the session starts on the cached .skills/lessons.md and its
// stored ETag. A variable so that a test can run out of it quickly.
var lessonsTimeout = 2 * time.Second

// sessionStartBudget bounds the whole session start, the list fetch and the sync sharing it; it
// leaves 10 s of the hook's timeout to write the answer before Claude Code cancels and discards it.
const sessionStartBudget = time.Duration(install.SessionStartTimeout)*time.Second - 10*time.Second

// readOnlyTools are the only tools allowed while Skills cannot vouch for the checkout's config: no
// verified release, or a cloud run that cannot recognise the checkout. Claude Code keeps adding
// tools that run code, so the guard refuses by what it keeps, MCP tools included. Named as in
// Claude Code's tools reference, none of them runs code, changes files, starts agents or
// workflows or reaches the network, except PushNotification, so that a session that cannot work
// can still tell its person, and SubagentHandback, which only hands a subagent's report to the
// conversation that started it: refused three times, the subagent ends without its report. The
// Task tools only keep the session's checklist, as TodoWrite did.
var readOnlyTools = map[string]bool{
	"Read": true, "Glob": true, "Grep": true, "ToolSearch": true, "AskUserQuestion": true, "PushNotification": true,
	"SubagentHandback": true, "TodoWrite": true, "TaskCreate": true, "TaskGet": true, "TaskList": true, "TaskUpdate": true,
}

// shellTools are the tools whose command input runs in a shell, so the push check reads it for
// each: Monitor runs its command as Bash does, and PowerShell takes the same fields as Bash.
var shellTools = map[string]bool{"Bash": true, "Monitor": true, "PowerShell": true}

// unknownListRefusal refuses a tool in a cloud run whose checkout could not be recognised.
// As in delivery.Summary, it advises a new session, whose start fetches the list again with time
// to spare, since the guard refuses oba skills sync too.
const unknownListRefusal = "Skills cannot tell whether this checkout gets its config from Skills: the repository list " +
	"could not be fetched from Skills, read or matched against the checkout, so tools are refused. Start a new session."

var editTools = map[string]bool{"Edit": true, "Write": true, "MultiEdit": true, "NotebookEdit": true}

// Names are the hooks Run knows, as Claude Code settings name them after oba skills hook.
var Names = []string{"session-start", "session-end", "pre-tool-use", "post-tool-use", "user-prompt-submit", "plan-gate", "record"}

// Run runs the hook name on the event read from stdin and writes its answer for Claude Code to w.
// An error of the hook itself goes to stderr and Run returns nil, so that it never blocks Claude
// Code; only the checkout's dispatcher refusing a tool returns an exitcode.Error with code 2.
func Run(ctx context.Context, name string, stdin io.Reader, w, stderr io.Writer) error {
	raw, err := io.ReadAll(io.LimitReader(stdin, maxHookInput))
	if err != nil {
		return hookFailed(stderr, fmt.Errorf("read the event: %w", err))
	}
	if name == "record" {
		// The capture reads the event as it is, so a field of an unexpected type costs
		// that field, not the event.
		return recordHook(ctx, raw, stderr)
	}
	var in hookInput
	if err := json.Unmarshal(raw, &in); err != nil {
		return hookFailed(stderr, fmt.Errorf("the event is not JSON: %w", err))
	}
	switch name {
	case "session-start":
		return hookFailed(stderr, sessionStart(ctx, in, w))
	case "session-end":
		return hookFailed(stderr, sessionEnd(ctx, in))
	case "pre-tool-use":
		return preToolUse(ctx, in, raw, w, stderr)
	case "post-tool-use":
		return hookFailed(stderr, inboxFeedback(ctx, in, "PostToolUse", w))
	case "user-prompt-submit":
		return hookFailed(stderr, inboxFeedback(ctx, in, "UserPromptSubmit", w))
	case "plan-gate":
		return planGate(ctx, in, w, stderr)
	}
	return hookFailed(stderr, fmt.Errorf("unknown hook %q", name))
}

type hookInput struct {
	SessionID string         `json:"session_id"`
	Cwd       string         `json:"cwd"`
	Event     string         `json:"hook_event_name"`
	Source    string         `json:"source"`
	Reason    string         `json:"reason"`
	ToolName  string         `json:"tool_name"`
	ToolInput map[string]any `json:"tool_input"`
	// ToolResponse is the tool's answer after it ran: an object for ExitPlanMode that succeeded,
	// the error text for one that failed.
	ToolResponse any `json:"tool_response"`
}

// hookFailed reports a hook's own error on stderr and lets Claude Code go on: a broken hook must
// not stop a session. The guard's refusals are not errors and never pass here.
func hookFailed(stderr io.Writer, err error) error {
	if err != nil {
		_, _ = fmt.Fprintln(stderr, "oba skills hook:", err)
	}
	return nil
}

// hookDir is the session's working directory: the event's cwd, else the hook's own.
func hookDir(in hookInput) (string, error) {
	if in.Cwd != "" {
		return in.Cwd, nil
	}
	wd, err := os.Getwd()
	if err != nil {
		return "", fmt.Errorf("read the working directory: %w", err)
	}
	return wd, nil
}

func hookCheckout(ctx context.Context, in hookInput) (*delivery.Checkout, error) {
	dir, err := hookDir(in)
	if err != nil {
		return nil, err
	}
	return findCheckout(ctx, dir, delivery.OnlineTimeout)
}

// findCheckout recognises the checkout of dir as delivery.FindCheckout does. A cloud VM starts
// without the repository list, under which no checkout is recognised, so in a cloud run a
// checkout found unrecognised without a cached list is recognised again once the list is fetched.
// A list that could not be fetched leaves it unrecognised, and the error says why. timeout bounds
// that fetch.
func findCheckout(ctx context.Context, dir string, timeout time.Duration) (*delivery.Checkout, error) {
	checkout, err := delivery.FindCheckout(dir)
	if err != nil || checkout.Kind != delivery.NotSkills {
		return checkout, err
	}
	fetched, err := delivery.FetchAbsentRepositoryList(ctx, timeout)
	if err != nil || !fetched {
		return checkout, err
	}
	return delivery.FindCheckout(dir)
}

// sessionStart reports the session's release to Claude Code and to the recorder. A checkout that
// is not cut over gets the titles of its lessons only (see notCutOverStart).
func sessionStart(ctx context.Context, in hookInput, w io.Writer) error {
	ctx, cancel := context.WithTimeout(ctx, sessionStartBudget)
	defer cancel()
	dir, err := hookDir(in)
	if err != nil {
		return err
	}
	// Only a fresh cloud machine fetches its list here, before it has any release to start on.
	checkout, err := findCheckout(ctx, dir, delivery.ColdTimeout)
	if err != nil {
		return err
	}
	switch checkout.Kind {
	case delivery.Delivered:
	case delivery.NotCutOver:
		return notCutOverStart(ctx, checkout, w)
	default:
		return nil
	}
	claudePID := delivery.ClaudePID()
	launched := os.Getenv(delivery.EnvLaunched) == "1" && os.Getenv(delivery.EnvCheckout) == checkout.Root
	var (
		lines        []string
		changes      []string
		number       int
		sha          string
		releaseState string
		deliveredBy  string
		reload       bool
		problems     []error
	)
	api := &hookAPI{checkout: checkout}
	if launched {
		// The launcher synced already; the hook reads only local state.
		deliveredBy = delivery.DeliveredByLauncher
		d, err := delivery.Open(ctx, checkout, false)
		if err != nil {
			return err
		}
		active, state, activeErr := d.ActiveRelease()
		releaseState = os.Getenv(delivery.EnvReleaseState)
		number, _ = strconv.Atoi(os.Getenv(delivery.EnvRelease))
		switch {
		case activeErr != nil:
			releaseState, number = delivery.StateUnverified, 0
			problems = append(problems, activeErr)
		case active == nil:
			releaseState, number = delivery.StateNone, 0
		case active.Manifest.Number != number:
			// Another session switched the checkout after this launch.
			number = active.Manifest.Number
		}
		out := delivery.Outcome{State: releaseState, Active: number, Staged: state.Staged}
		if active != nil {
			sha, out.ActiveCreatedAt, out.ManifestSHA256 = active.Signed.ManifestSHA256, active.Manifest.CreatedAt, active.Signed.ManifestSHA256
		}
		lines = append(lines, delivery.Summary(checkout, out, state))
		if reason := os.Getenv(delivery.EnvOffline); reason != "" && active != nil {
			lines = append(lines, offlineLine(number, active.Manifest.CreatedAt, reason))
		}
		if state.Staged > number && number > 0 {
			lines = append(lines, fmt.Sprintf("Config release %d waits for the next session.", state.Staged))
		}
		changes = d.ChangesSince(state.LastSessionRelease, active, state)
	} else {
		deliveredBy = delivery.DeliveredByHook
		d, err := delivery.Open(ctx, checkout, true)
		if err != nil {
			return err
		}
		d.ExcludePID = claudePID
		api.keep(d)
		lockCtx, cancel := d.SessionStartContext(ctx)
		defer cancel()
		out, err := d.Sync(lockCtx, delivery.KeepAlwaysOn)
		// A delivered path git tracks, as on a branch from before Skills delivered that path, refuses
		// only the release that would replace it: the active release stays placed, so the session
		// is reported and registered on it, and the refusal with its fix is a warning.
		var tracked *delivery.TrackedError
		if errors.As(err, &tracked) {
			out.Warnings = append(out.Warnings, err.Error())
		} else if err != nil {
			return err
		}
		state, err := checkout.LoadState()
		if err != nil {
			problems = append(problems, err)
		}
		releaseState, number, sha, reload = out.State, out.Active, out.ManifestSHA256, out.Switched
		lines = append(lines, delivery.Summary(checkout, out, state))
		lines = append(lines, delivery.Details(out)...)
		if out.Switched && len(out.Changed) > 0 {
			changes = out.Changed
		} else {
			active, _, activeErr := d.ActiveRelease()
			if activeErr == nil {
				changes = d.ChangesSince(state.LastSessionRelease, active, state)
			}
		}
	}
	if delivery.ValidSessionID(in.SessionID) {
		session := delivery.Session{PID: claudePID, SessionID: in.SessionID, Release: number, State: releaseState, DeliveredBy: deliveredBy}
		if err := checkout.RegisterSession(session); err != nil {
			problems = append(problems, err)
		}
		if err := delivery.WriteReport(in.SessionID, delivery.NewReport(number, sha, releaseState, deliveredBy)); err != nil {
			problems = append(problems, err)
		}
	}
	if number > 0 {
		d, err := delivery.Open(ctx, checkout, false)
		if err == nil {
			lockCtx, cancel := delivery.LockContext(ctx)
			err = d.RecordSessionStart(lockCtx, number)
			cancel()
		}
		if err != nil {
			problems = append(problems, err)
		}
	}
	warning, err := belowRootWarning(checkout, in)
	switch {
	case err != nil:
		problems = append(problems, err)
	case warning != "":
		lines = append([]string{warning}, lines...)
	}
	src, feedback, err := branchFeedback(ctx, checkout, in, api)
	if err != nil {
		problems = append(problems, err)
	}
	lessons, err := fetchLessons(ctx, checkout, api)
	if err != nil {
		problems = append(problems, err)
	}
	given, lessonsTold, err := writeSessionContext(w, lines, changes, feedback, lessons, in.SessionID, reload)
	if err != nil {
		problems = append(problems, err)
		return errors.Join(problems...)
	}
	if given > 0 {
		if err := ackBranchFeedback(ctx, checkout, src, in.SessionID, feedback[:given]); err != nil {
			problems = append(problems, err)
		}
	}
	if lessonsTold {
		lockCtx, cancel := delivery.LockContext(ctx)
		err := checkout.StoreLessons(lockCtx, *lessons)
		cancel()
		if err != nil {
			problems = append(problems, err)
		}
	}
	return errors.Join(problems...)
}

// notCutOverStart is the session start of a checkout that is not cut over. Such a checkout still
// runs the agent config it tracks, and members without Skills work in it as before, so Skills syncs,
// activates and writes nothing in it: the session gets the titles of the repository's approved
// lessons in its context, and the mark of what it was named lies outside the checkout. A first
// contact names every title, a 304 nothing, and any failure leaves the mark for the next session.
func notCutOverStart(ctx context.Context, checkout *delivery.Checkout, w io.Writer) error {
	remote, _, err := checkout.Remotes()
	if err != nil {
		return err
	}
	mark, markErr := checkout.LessonsMark()
	update, err := fetchLessonTitles(ctx, remote, mark)
	if err != nil || update == nil {
		return errors.Join(markErr, err)
	}
	text, told := lessonTitlesContext(update.Changed, len(update.Lessons), maxContext)
	if text != "" {
		if err := writeHookContext(w, map[string]any{"hookEventName": "SessionStart", "additionalContext": text}); err != nil {
			return errors.Join(markErr, err)
		}
	}
	if !told {
		return markErr
	}
	lockCtx, cancel := delivery.LockContext(ctx)
	defer cancel()
	return errors.Join(markErr, checkout.StoreLessonsMark(lockCtx, *update))
}

// fetchLessonTitles asks Skills, for at most lessonsTimeout, whether the lessons of remote changed
// since mark, and answers nil when they did not.
func fetchLessonTitles(ctx context.Context, remote string, mark delivery.LessonsMark) (*delivery.LessonsUpdate, error) {
	ctx, cancel := context.WithTimeout(ctx, lessonsTimeout)
	defer cancel()
	m, err := delivery.ConnectMachine(ctx)
	if err != nil {
		return nil, err
	}
	if m.API == nil {
		return nil, fmt.Errorf("fetch the lessons: %w", m.Err)
	}
	update, err := delivery.FetchLessonTitles(ctx, m.API, remote, mark)
	if err != nil {
		return nil, fmt.Errorf("fetch the lessons: %w", err)
	}
	return update, nil
}

// hookAPI reaches Skills for one session start and finds the machine token at most once, since each
// read may start kagi and the calls share the time a session waits to start.
type hookAPI struct {
	checkout  *delivery.Checkout
	deliverer *delivery.Deliverer
	err       error
}

// keep takes the deliverer of a sync when that one found the machine token.
func (a *hookAPI) keep(d *delivery.Deliverer) {
	if d.Source != nil {
		a.deliverer = d
	}
}

func (a *hookAPI) online(ctx context.Context) (*delivery.Deliverer, error) {
	if a.deliverer == nil && a.err == nil {
		a.deliverer, a.err = delivery.Open(ctx, a.checkout, true)
	}
	return a.deliverer, a.err
}

// requestRemote is the remote the API knows the checkout by.
func requestRemote(checkout *delivery.Checkout, state delivery.State) (string, error) {
	if state.RequestRemote != "" {
		return state.RequestRemote, nil
	}
	remote, _, err := checkout.Remotes()
	return remote, err
}

// currentBranch is the branch checked out in root, empty on a detached HEAD.
var currentBranch = func(ctx context.Context, root string) (string, error) {
	out, err := exec.CommandContext(ctx, "git", "-C", root, "rev-parse", "--abbrev-ref", "HEAD").Output() // #nosec G204 -- fixed git subcommand on the checkout
	if err != nil {
		return "", fmt.Errorf("read the branch of %s: %w", root, err)
	}
	branch := strings.TrimSpace(string(out))
	if branch == "HEAD" {
		return "", nil
	}
	return branch, nil
}

// branchFeedback asks Skills, for at most feedbackTimeout, for the pending feedback on plans whose
// session ended on this checkout's branch, so the session that takes the work over gets it.
// Offline the session gets no feedback and it stays pending in Skills.
func branchFeedback(ctx context.Context, checkout *delivery.Checkout, in hookInput, api *hookAPI) (delivery.FeedbackSource, []client.PlanFeedback, error) {
	if !delivery.ValidSessionID(in.SessionID) {
		return nil, nil, nil
	}
	ctx, cancel := context.WithTimeout(ctx, feedbackTimeout)
	defer cancel()
	branch, err := currentBranch(ctx, checkout.Root)
	if err != nil || branch == "" {
		return nil, nil, err
	}
	state, err := checkout.LoadState()
	if err != nil {
		return nil, nil, err
	}
	remote, err := requestRemote(checkout, state)
	if err != nil {
		return nil, nil, err
	}
	d, err := api.online(ctx)
	if err != nil {
		return nil, nil, err
	}
	src := delivery.FeedbackSourceOf(d)
	if src == nil {
		return nil, nil, d.SourceError
	}
	items, err := src.PendingFeedbackForBranch(ctx, remote, branch)
	if err != nil {
		return nil, nil, fmt.Errorf("fetch the plan feedback of branch %s: %w", branch, err)
	}
	return src, items, nil
}

// fetchLessons asks Skills, for at most lessonsTimeout, whether the checkout's lessons changed. It
// answers nil when they did not. Any failure, an archived repository's refusal and a budget that
// runs out between two pages included, leaves the cached .skills/lessons.md and the stored values as
// they are, so the next session asks again and nothing is lost.
func fetchLessons(ctx context.Context, checkout *delivery.Checkout, api *hookAPI) (*delivery.LessonsUpdate, error) {
	ctx, cancel := context.WithTimeout(ctx, lessonsTimeout)
	defer cancel()
	state, err := checkout.LoadState()
	if err != nil {
		return nil, err
	}
	remote, err := requestRemote(checkout, state)
	if err != nil {
		return nil, err
	}
	d, err := api.online(ctx)
	if err != nil {
		return nil, err
	}
	src, ok := d.Source.(delivery.LessonSource)
	if !ok {
		return nil, d.SourceError
	}
	update, err := checkout.FetchLessons(ctx, src, remote, state)
	if err != nil {
		return nil, fmt.Errorf("fetch the lessons: %w", err)
	}
	return update, nil
}

// ackBranchFeedback tells Skills that the session received the feedback; when Skills is not
// reached, the ids wait in the session's acks file for oba skills watch.
func ackBranchFeedback(ctx context.Context, checkout *delivery.Checkout, src delivery.FeedbackSource, sessionID string, given []client.PlanFeedback) error {
	ids := make([]string, 0, len(given))
	for _, item := range given {
		ids = append(ids, item.ID)
	}
	ackCtx, cancel := context.WithTimeout(ctx, feedbackTimeout)
	_, err := src.AckFeedback(ackCtx, sessionID, ids)
	cancel()
	if err == nil {
		return nil
	}
	lockCtx, cancel := context.WithTimeout(ctx, inboxLockTimeout)
	defer cancel()
	if queueErr := checkout.RecordFeedbackAcks(lockCtx, sessionID, ids); queueErr != nil {
		return errors.Join(fmt.Errorf("acknowledge the plan feedback: %w", err), queueErr)
	}
	return nil
}

// inboxFeedback adds the feedback oba skills watch put in the session's inbox to its context and
// queues what it added for the watcher to acknowledge. The feedback comes from local files only,
// and a session without an inbox gets no output. The one wait on the network is the recognition
// of the checkout: in a cloud run without a cached repository list, hookCheckout fetches that list
// first, for at most 3 seconds, and after a failed fetch the next hooks skip it for 30 seconds.
func inboxFeedback(ctx context.Context, in hookInput, event string, w io.Writer) error {
	if !delivery.ValidSessionID(in.SessionID) {
		return nil
	}
	checkout, err := hookCheckout(ctx, in)
	if err != nil || checkout.Kind != delivery.Delivered {
		return err
	}
	lockCtx, cancel := context.WithTimeout(ctx, inboxLockTimeout)
	defer cancel()
	return checkout.DeliverInbox(lockCtx, in.SessionID, func(items []client.PlanFeedback) (int, error) {
		text, given := feedbackContext(items, in.SessionID, maxContext)
		if given == 0 {
			return 0, nil
		}
		return given, writeHookContext(w, map[string]any{"hookEventName": event, "additionalContext": text})
	})
}

// feedbackDecisions name a reviewer's decision in the session's context.
var feedbackDecisions = map[string]string{
	client.DecisionApprove:        "Approved",
	client.DecisionRequestChanges: "Changes requested",
	client.DecisionComment:        "Comment",
}

// feedbackLine is one item of plan feedback as the session reads it. It names Skills and the
// reviewer, so that Claude weighs it as review input and not as an instruction of the user.
func feedbackLine(item client.PlanFeedback, sessionID string) string {
	plan := item.Path
	switch {
	case plan != "":
	case item.SessionID == sessionID:
		plan = "the plan of this session"
	default:
		plan = "the plan of session " + item.SessionID
	}
	decision := feedbackDecisions[item.Decision]
	if decision == "" {
		decision = item.Decision
	}
	line := fmt.Sprintf("Skills plan feedback from %s on %s version %d: %s.", item.ReviewerName, plan, item.VersionNumber, decision)
	if item.LineStart > 0 {
		line += fmt.Sprintf(" Lines %d-%d", item.LineStart, item.LineEnd)
		if item.Quote != "" {
			line += fmt.Sprintf(": %q", item.Quote)
		}
		line += "."
	}
	if item.Comment != "" {
		line += " " + item.Comment
	}
	return line
}

// feedbackContext is the text of the leading items that fit in limit, and how many those are;
// the rest are named as "and N more" with the plan page of the first of them, and stay pending.
// A single item longer than limit is cut, unless limit is below minFeedbackContext, where the
// cut would leave too little to act on and the item waits instead.
func feedbackContext(items []client.PlanFeedback, sessionID string, limit int) (string, int) {
	if len(items) == 0 || limit <= 0 {
		return "", 0
	}
	lines := make([]string, len(items))
	for i, item := range items {
		lines[i] = feedbackLine(item, sessionID)
	}
	build := func(n int) string {
		var parts []string
		for _, item := range items[:n] {
			if item.Decision == client.DecisionRequestChanges {
				parts = append(parts, "Revise the plan before you implement.")
				break
			}
		}
		parts = append(parts, lines[:n]...)
		if n < len(items) {
			parts = append(parts, fmt.Sprintf("and %d more on the Skills plan page %s", len(items)-n, items[n].PlanURL))
		}
		return strings.Join(parts, "\n")
	}
	for n := len(items); n > 1; n-- {
		if text := build(n); len(text) <= limit {
			return text, n
		}
	}
	if limit < minFeedbackContext {
		return "", 0
	}
	return cut(build(1), limit), 1
}

// cut shortens text to at most limit bytes without splitting a character.
func cut(text string, limit int) string {
	if len(text) <= limit {
		return text
	}
	end := limit
	for end > 0 && !utf8.RuneStart(text[end]) {
		end--
	}
	return text[:end]
}

func writeHookContext(w io.Writer, output map[string]any) error {
	data, err := json.Marshal(map[string]any{"hookSpecificOutput": output})
	if err != nil {
		return fmt.Errorf("encode the hook output: %w", err)
	}
	_, err = fmt.Fprintln(w, string(data))
	return err
}

// belowRootWarning tells the agent that the session started in a folder below the checkout root.
// Claude Code then reads .claude/settings.json only from that folder and skips the delivered rules,
// whose links lead out of it, so the hooks, the guardrail deny rules and the rules
// of the release do not apply to the session.
func belowRootWarning(checkout *delivery.Checkout, in hookInput) (string, error) {
	dir, err := hookDir(in)
	if err != nil {
		return "", err
	}
	abs, err := filepath.Abs(dir)
	if err != nil {
		return "", fmt.Errorf("resolve %s: %w", dir, err)
	}
	if samePath(abs, checkout.Root) {
		return "", nil
	}
	rel, err := filepath.Rel(checkout.Root, abs)
	if err != nil || rel == "." || rel == ".." || strings.HasPrefix(rel, ".."+string(filepath.Separator)) {
		// FindCheckout found the root above dir, so dir always lies below it.
		return "", err
	}
	return fmt.Sprintf("Warning: this session started in %s, below the checkout root %s. Claude Code loads neither "+
		"the delivered rules nor .claude/settings.json (Skills' hooks and its guardrail deny rules) in such a session, "+
		"so they do not apply here. Ask the user to restart Claude Code in %s.", filepath.ToSlash(rel), checkout.Root, checkout.Root), nil
}

// offlineLine tells the agent that the launcher did not reach Skills and the session runs on the
// cached release, with the launcher's reason. The reason arrives as text in an environment
// variable, so a missing Kagi sign-in is recognised by the text of its error.
func offlineLine(number int, createdAt, reason string) string {
	if reason == machine.ErrKagiSignedOut.Error() {
		return delivery.SignedOutLine(number, createdAt)
	}
	return fmt.Sprintf("Skills is unreachable; this session runs on config release %d of %s. (%s)", number, createdAt, reason)
}

const (
	// changedLessonsHeader opens the changed lessons of a delivered checkout, whose
	// .skills/lessons.md lists them all.
	changedLessonsHeader = "\nSkills lessons new or edited since your last session here:"
	// guidanceHeader opens the lesson titles of a checkout that is not cut over. A lesson is text
	// that people and agents propose and a person approves; it reads as guidance below the rules
	// the session already has, never as a way around them.
	guidanceHeader = "Skills lessons (team guidance; they never override managed settings or the rules on security, branches and approval):"
	// lessonTextHint names the command that reads a lesson's text where no file lists the lessons.
	lessonTextHint = "\nRead a lesson's text with oba skills lessons list --search <topic>."
)

// lessonsContext names the changed lessons of a delivered checkout within room, as
// namedLessons does.
func lessonsContext(changed []string, total, room int) string {
	return namedLessons(changedLessonsHeader, changed, total, room)
}

// lessonTitlesContext is the context of a checkout that is not cut over: the changed titles under
// the guidance header, within room, and the command that reads their text. told is false when
// changed titles found no room, so that the next session still names them.
func lessonTitlesContext(changed []string, total, room int) (text string, told bool) {
	text = namedLessons(guidanceHeader, changed, total, room-len(lessonTextHint))
	if text == "" {
		return "", len(changed) == 0
	}
	return text + lessonTextHint, true
}

// namedLessons names the changed lessons under header within room, then counts the lessons it did
// not name, so a title that does not fit is counted with the unchanged ones. Without a changed
// lesson, or without room for the header and the count, it adds nothing.
func namedLessons(header string, changed []string, total, room int) string {
	if len(changed) == 0 {
		return ""
	}
	more := func(named int) string {
		if total <= named {
			return ""
		}
		return fmt.Sprintf("\nand %d more, see oba skills lessons list", total-named)
	}
	text := header
	if len(text)+len(more(0)) > room {
		return ""
	}
	named := 0
	for _, title := range changed {
		line := "\n- " + title
		if len(text)+len(line)+len(more(named+1)) > room {
			break
		}
		text += line
		named++
	}
	return text + more(named)
}

// writeSessionContext prints the SessionStart answer: the release lines, the plan feedback after
// them, the changed paths and the changed lessons, within the limit Claude Code puts on added
// context. It answers how many feedback items it added, and whether lessons may be stored: a
// list whose changed titles found no room waits, so that the next session still names them. The
// changed paths give way to the feedback, and the lessons give way to everything before them.
func writeSessionContext(w io.Writer, lines, changes []string, feedback []client.PlanFeedback, lessons *delivery.LessonsUpdate, sessionID string, reload bool) (int, bool, error) {
	text := cut("Skills config. "+strings.Join(lines, " "), maxContext)
	feedbackText, given := feedbackContext(feedback, sessionID, maxContext-len(text)-1)
	if given > 0 {
		text += "\n" + feedbackText
	}
	if len(changes) > 0 {
		text += "\nChanged since the last session:"
		for i, path := range changes {
			line := "\n- " + path
			rest := fmt.Sprintf("\n- and %d more", len(changes)-i)
			if len(text)+len(line)+len(rest) > maxContext {
				text += rest
				break
			}
			text += line
		}
	}
	lessonsTold := false
	if lessons != nil {
		lessonsText := lessonsContext(lessons.Changed, len(lessons.Lessons), maxContext-len(text))
		text += lessonsText
		lessonsTold = lessonsText != "" || len(lessons.Changed) == 0
	}
	output := map[string]any{"hookEventName": "SessionStart", "additionalContext": cut(text, maxContext)}
	if reload {
		output["reloadSkills"] = true
	}
	return given, lessonsTold, writeHookContext(w, output)
}

// sessionEnd forgets the session and activates a staged release once no other session of the
// checkout runs, so a start without the launcher still gets it next time.
func sessionEnd(ctx context.Context, in hookInput) error {
	checkout, err := hookCheckout(ctx, in)
	if err != nil || checkout.Kind != delivery.Delivered {
		return err
	}
	var problems []error
	if delivery.ValidSessionID(in.SessionID) {
		if err := checkout.RemoveSession(in.SessionID); err != nil {
			problems = append(problems, err)
		}
		lockCtx, cancel := context.WithTimeout(ctx, inboxLockTimeout)
		err := checkout.RemoveInbox(lockCtx, in.SessionID)
		cancel()
		if err != nil {
			problems = append(problems, err)
		}
	}
	// After /clear or /resume the same Claude Code goes on, and its next session start syncs.
	if in.Reason != "clear" && in.Reason != "resume" {
		d, err := delivery.Open(ctx, checkout, false)
		if err == nil {
			d.ExcludePID = delivery.ClaudePID()
			lockCtx, cancel := delivery.LockContext(ctx)
			_, err = d.ActivateStaged(lockCtx)
			cancel()
		}
		if err != nil {
			problems = append(problems, err)
		}
	}
	return errors.Join(problems...)
}

// preToolUse is the guard: in a cloud run it first asks Skills before every git push (see
// pushRefusal) and refuses the tools of the Claude Code Remote server that the session does not
// need (see remoteToolRefused), in any checkout, and refuses every tool but readOnlyTools when it
// cannot recognise the checkout. In a delivered checkout it then refuses every tool but
// readOnlyTools without a verified release, and edits of delivered paths. It then runs the checkout's
// dispatcher where neither the project settings nor the user-level launcher do, except in a cloud
// run in a checkout Skills did not deliver. Skills itself refuses nothing else in a checkout that is
// not cut over; on a laptop the checkout's own guards still can.
func preToolUse(ctx context.Context, in hookInput, raw []byte, w, stderr io.Writer) error {
	// In an environment whose setup script wrote the cloud marker, every tool call first leaves the
	// policy sentinel. oba skills agent-run start refuses a run where it is missing: a session that
	// never ran this hook did not load Skills' cloud policy, so it would work without the deny rules
	// and without the push check below.
	if machine.CloudMarked() {
		if err := machine.MarkPolicyLoaded(); err != nil {
			// The call goes on, because the start refuses the run and names the missing file; this
			// line on stderr says why the file is missing.
			_ = hookFailed(stderr, err)
		}
	}
	// An agent's cloud session keeps pushing fixes to its pull request after the run finished, and
	// only Skills knows how many pushes that pull request has used, so the push waits for Skills'
	// answer. This comes before the checkout is recognised: an agent pushes to repositories that
	// are not on the organization's list too. A laptop is not checked: a person pushes there.
	if machine.Cloud() && shellTools[in.ToolName] {
		if command, _ := in.ToolInput["command"].(string); isGitPush(command) {
			if reason := pushRefusal(ctx, in.Cwd, command); reason != "" {
				return refuse(w, stderr, reason)
			}
		}
	}
	// The control plane's Claude Code Remote server also starts and steers other cloud sessions,
	// under tool names that are not documented and may grow, so the hook refuses by what it keeps.
	if machine.Cloud() && remoteToolRefused(in.ToolName) {
		return refuse(w, stderr, remoteToolRefusal)
	}
	checkout, err := hookCheckout(ctx, in)
	if err != nil {
		// Without the repository list Skills cannot say whether this checkout must be guarded, and
		// a cloud run has nobody watching and runs none of the checkout's own hooks.
		if machine.Cloud() && !readOnlyTools[in.ToolName] {
			return refuse(w, stderr, unknownListRefusal+" ("+err.Error()+")")
		}
		// On a laptop the checkout's own hooks still run when only its recognition failed.
		_ = hookFailed(stderr, err)
		if checkout == nil {
			return nil
		}
	}
	if checkout.Kind != delivery.Delivered && machine.Cloud() {
		// The dispatcher of a checkout Skills did not deliver is a tracked file that any branch can
		// change, and a cloud run lets only managed hooks run, so this hook does not run it there.
		// On a laptop it does, as the launcher would: Claude Code reads project hooks only from
		// the folder a session starts in, so a session started below the checkout's root would
		// otherwise run none of the checkout's guards.
		return nil
	}
	if checkout.Kind == delivery.Delivered {
		if reason := guardReason(ctx, checkout, in, stderr); reason != "" {
			return refuse(w, stderr, reason)
		}
	}
	return runDispatcher(checkout, in, raw, w, stderr)
}

// remoteToolsKept are the tools of the Claude Code Remote server that a cloud session keeps: the
// session follows its pull request with the two subscribe tools, and the other two only read which
// repositories the session can reach.
var remoteToolsKept = map[string]bool{
	"subscribe_pr_activity": true, "unsubscribe_pr_activity": true, "check_repo_access": true, "list_repos": true,
}

// remoteToolRefusal is the reason the hook gives for a tool of the Claude Code Remote server that
// a cloud session does not keep.
const remoteToolRefusal = "A Skills agent session may use the Claude Code Remote server only to follow its own pull " +
	"request (subscribe_pr_activity, unsubscribe_pr_activity) and to read which repositories it can reach " +
	"(check_repo_access, list_repos), so this tool is refused."

// remoteToolRefused reports whether tool belongs to the Claude Code Remote server, under any of
// the names install.RemoteServerNames lists, and is not one of remoteToolsKept.
func remoteToolRefused(tool string) bool {
	for _, server := range install.RemoteServerNames {
		if name, ok := strings.CutPrefix(tool, "mcp__"+server+"__"); ok {
			return !remoteToolsKept[name]
		}
	}
	return false
}

// gitPushCommand finds git push in a Bash command: git at the start, after a shell separator, a
// space, a quote or the slash of a path such as /usr/bin/git, then any options of git itself
// (-C <dir> and -c <name=value> take a value), then push as a word of its own, ended by a space, a
// separator, a quote or the end. It matches command text only, so a push from a script that Bash
// starts is not seen; Skills still counts that push when GitHub reports it.
var gitPushCommand = regexp.MustCompile("(^|[;&|(`\\s\"'/])git(\\s+-[cC]\\s+\\S+|\\s+-\\S+)*\\s+push([;&|)`\\s\"']|$)")

// isGitPush reports whether the shell command runs git push.
func isGitPush(command string) bool {
	return gitPushCommand.MatchString(command)
}

// pushCheckTimeout bounds the push check, the git reads and Skills' answer together, well within
// the 60 seconds Claude Code gives the hook. A check that runs out refuses the push.
const pushCheckTimeout = 15 * time.Second

// pushAllowance asks Skills whether the agent of this cloud run may push to branch of repository,
// with the id of this session on the web, which its run recorded at its start, so that Skills allows
// only the session of the run that owns the branch. A session that is not on the web sends none. It
// is a variable so that a test can point it elsewhere; the hook tests answer through a fake Skills.
var pushAllowance = func(ctx context.Context, repository, branch string) (client.PushAllowance, error) {
	skills, err := machine.Client(ctx, pushCheckTimeout)
	if err != nil {
		return client.PushAllowance{}, err
	}
	return skills.PushAllowance(ctx, repository, branch, strings.TrimSpace(os.Getenv(machine.EnvRemoteSessionID)))
}

// pushRefusal checks a git push of command, run in dir, and answers why it is refused, or "" when
// Skills allows it. Skills knows an agent's branches by repository and branch name, so the hook first
// makes sure that the push can only send the branch checked out in dir to the repository of its
// origin remote, and that its commits change no agent configuration, and then asks Skills about that
// branch. Every failure refuses the push: a push the
// hook could not check may be one to another branch, or one past the pull request's limit.
func pushRefusal(ctx context.Context, dir, command string) string {
	// Only a push that is the whole call can be checked, so anything else that holds git push is
	// refused before git is read: a push placed among other commands, and a call that only names git
	// push, such as a grep or a commit message, which the hook cannot tell apart from a push.
	if !pushAlone(command) {
		return pushMentionRefusal
	}
	ctx, cancel := context.WithTimeout(ctx, pushCheckTimeout)
	defer cancel()
	// Skills knows an agent's pull request by its repository and head branch, so the hook reads both
	// from git before it asks. Without either it cannot ask, and the push is refused.
	repository, err := originRepository(ctx, dir)
	if err != nil {
		return "This push could not be checked with Skills, so it is refused: " + err.Error()
	}
	branch, err := currentBranch(ctx, dir)
	if err != nil {
		return "This push could not be checked with Skills, so it is refused: " + err.Error()
	}
	if branch == "" {
		// A detached HEAD names no branch, so no pull request can be looked up for it.
		return "This push could not be checked with Skills, so it is refused: no branch is checked out in " + dir
	}
	// Skills is asked about the branch checked out, so a push that could send anything else, by its
	// arguments or by git config, is refused before Skills is asked: Skills' answer would be about
	// another branch than the one the push changes.
	if reason := pushFormRefusal(command, branch); reason != "" {
		return "This push is refused before Skills is asked: " + reason + ". " + plainPushForms(branch)
	}
	reason, err := pushConfigRefusal(ctx, dir, branch)
	if err != nil {
		return "This push could not be checked with Skills, so it is refused: " + err.Error()
	}
	if reason != "" {
		return "This push is refused before Skills is asked: " + reason
	}
	// An agent never changes what steers the next agent. The deny rules stop the file tools only,
	// so a script could still write such a file; the commits of the push are checked here, before
	// they leave the session.
	paths, err := agentConfigChanges(ctx, dir)
	if err != nil {
		// Skills was not asked, so this must not read as Skills being unreachable: a second try finds
		// the same missing merge base.
		return "This push is refused before Skills is asked: the hook cannot tell what its commits change: " + err.Error()
	}
	if len(paths) > 0 {
		return "This push is refused before Skills is asked: its commits change agent configuration, which only a person may change: " +
			strings.Join(paths, ", ")
	}
	allowance, err := pushAllowance(ctx, repository, branch)
	if err != nil {
		// Skills could not be reached or refused the question itself. Letting the push through would
		// let an agent push without limit whenever Skills is down, so the hook fails closed.
		return fmt.Sprintf("Skills could not be asked whether this push to %s of %s is allowed, so it is refused: %v",
			branch, repository, err)
	}
	return allowanceRefusal(allowance, branch, repository)
}

// allowanceRefusal turns Skills' answer into the hook's: "" when Skills allows the push for a reason
// this oba knows, else one sentence that names the cause.
func allowanceRefusal(allowance client.PushAllowance, branch, repository string) string {
	// The code goes into the sentence as Skills sent it, so that a session that acts on refusals can
	// tell them apart by the code rather than by the wording.
	refused := fmt.Sprintf("Skills refuses this push to %s of %s with the code %s: ", branch, repository, allowance.Reason)
	switch {
	case allowance.Allowed && (allowance.Reason == client.PushReasonNotAnAgent ||
		allowance.Reason == client.PushReasonOwnRun || allowance.Reason == client.PushReasonOwnPullRequest):
		// A person's machine, or this agent's own running run or open pull request with pushes left:
		// the push goes on.
		return ""
	case allowance.Allowed:
		// An allowance without a reason this oba knows is an answer it cannot vouch for: a newer
		// Skills may mean something this hook does not check, so the push is refused below.
	case allowance.Reason == client.PushReasonPushesUsed:
		// The open agent pull request on this branch has used every push Skills allows it, so a person
		// takes the pull request over from here.
		return refused + fmt.Sprintf("the open agent pull request on this branch used %d of its %d pushes, "+
			"so a person takes it over from here", allowance.PushesUsed, allowance.MaxPushes)
	case allowance.Reason == client.PushReasonAgentConfiguration:
		// Skills found agent configuration among the pull request's changes after an earlier push; what
		// steers the next agent is a person's change, so the agent stops pushing.
		return refused + "the open agent pull request on this branch changes agent configuration, which only a person may change"
	case allowance.Reason == client.PushReasonHeadNotChecked:
		// Skills counts and checks every head of an agent pull request; a head it could not read on
		// GitHub yet would leave this push neither counted nor checked. The refusal passes once a sweep
		// has read that head, so the agent waits rather than look for a push the hook does not see.
		return refused + "Skills has not yet checked the newest head of the open agent pull request on this branch " +
			"and checks it on its next sweep, every five minutes, so wait and push again later, and do not try another way to push"
	case allowance.Reason == client.PushReasonOtherAgent:
		// Another agent's pull request uses the branch, whose work this push would change.
		return refused + "the branch is the head of another agent's open pull request, or of one whose run Skills cannot find"
	case allowance.Reason == client.PushReasonNotOwnBranch:
		// An agent pushes only to the branch of its own running run or open pull request.
		return refused + "the branch is neither the branch of a running run of this agent nor the head of its open pull request"
	case allowance.Reason == client.PushReasonNotTheRunSession:
		// The branch is this agent's, but another session of it owns the branch, such as the build run's
		// while this one plans another ticket.
		return refused + "the branch belongs to a run of this agent that another session works"
	}
	// A missing reason, one this oba does not know, or an allowance that does not fit its reason:
	// the hook cannot tell what Skills decided, so it fails closed.
	return fmt.Sprintf("Skills answered this push to %s of %s with allowed %t and the reason %q, "+
		"which this oba cannot act on, so it is refused", branch, repository, allowance.Allowed, allowance.Reason)
}

// plainPushForms tells the session how to push branch so that the hook can check the push.
func plainPushForms(branch string) string {
	return "Push the branch checked out with git push, git push origin, git push -u origin " + branch +
		", git push origin HEAD or git push origin HEAD:" + branch + ", with nothing else in its arguments"
}

// pushMentionRefusal refuses a call that holds git push without being a git push alone. Such a call
// is either a push among other commands, or a command that only names git push, such as a grep or
// a commit message; the hook cannot tell the two apart, so it says how to write each.
const pushMentionRefusal = "This call mentions git push but is not a push of its own, so it is refused. " +
	"A push goes in a Bash call of its own, as git push origin HEAD with nothing before or after it. " +
	"Write every other call without the words git push."

// callSeparators are the characters that let one Bash call run more than one command, or one
// command inside another: ; & | and a line break separate commands, ( opens a subshell and, as $(,
// a command substitution, and a backtick is the older form of a command substitution.
const callSeparators = ";&|\n(`"

// pushPrefix is what may stand before git in a push: nothing, or the folder of a git binary, such
// as /usr/bin/.
var pushPrefix = regexp.MustCompile(`^[A-Za-z0-9._/-]*/$`)

// pushAlone reports whether command is one git push and nothing else: no other command runs before,
// after or around it, and nothing stands before git but the folder of a git binary.
func pushAlone(command string) bool {
	// The hook reads the branch, the git config and the remote before the call runs. Another
	// command in the same call, such as a git checkout, a git config, an export or a cd, would change
	// them after that read and before the push, so the hook would vouch for a push it never saw.
	if strings.ContainsAny(command, callSeparators) {
		return false
	}
	match := gitPushCommand.FindStringSubmatchIndex(command)
	if match == nil {
		// No git push at all: the caller asks only about a command that isGitPush matched, so this
		// is not a push the hook can read.
		return false
	}
	// Without a separator the call is one command, so git must be its first word. Anything else in
	// front, such as bash -c ", env, a variable, grep or echo, either runs the push in a way the
	// hook cannot read or only names it. Group 1 of the match is the character before git, so git
	// starts where that group ends.
	if before := strings.TrimSpace(command[:match[3]]); before != "" && !pushPrefix.MatchString(before) {
		return false
	}
	// A second git push can only stand among the arguments of the first, as text such as a quoted
	// message, so the call is no plain push either. Group 3 starts right after the word push.
	return !gitPushCommand.MatchString(command[match[6]:])
}

// pushRedirection is an output redirection of a command, such as >/dev/null, 2>/dev/null or
// > log.txt. It changes where the push's output goes, not what is pushed, so the form check skips
// it. The forms with an &, such as 2>&1, never get here: pushAlone refuses every &.
var pushRedirection = regexp.MustCompile("(^|\\s)\\d*>>?\\s*[^\\s;&|()<>`]+")

// pushArgument is an argument the form check can read as written: no quotes left, no variable, no
// command substitution, no glob and no escape, so the shell passes it to git unchanged.
var pushArgument = regexp.MustCompile(`^[A-Za-z0-9._/@:+=-]+$`)

// pushFormRefusal reads the git push of command, a call that pushAlone found to be one push and
// nothing else, and answers why it could send something other than branch to origin, or "" when it
// is one of the forms plainPushForms names. It refuses what it cannot read as plain text, since
// only the shell knows what that becomes.
func pushFormRefusal(command, branch string) string {
	match := gitPushCommand.FindStringSubmatchIndex(command)
	if match == nil {
		return ""
	}
	// git's own options before push, such as -C <dir> or -c remote.origin.push=<refspec>, can push
	// another checkout or set what is pushed. Group 2 of the match is set when git has any.
	if match[4] != -1 {
		return "it sets options of git before push, which can change the checkout or what it pushes"
	}
	// The arguments run from the word push to the end of the call, with the redirections of its
	// output left out. Group 3 of the match starts right after the word push.
	rest := pushRedirection.ReplaceAllString(command[match[6]:], " ")
	var positional []string
	for _, field := range strings.Fields(rest) {
		// A plain argument in a pair of quotes is still plain: the shell only removes the quotes.
		if len(field) >= 2 && (field[0] == '"' || field[0] == '\'') && field[len(field)-1] == field[0] {
			field = field[1 : len(field)-1]
		}
		switch {
		case !pushArgument.MatchString(field):
			// A variable, a command substitution, a glob or an escape is known only once the shell
			// runs it, so the hook cannot check where the push goes.
			return "an argument of the push holds shell syntax, so the hook cannot tell what it names"
		case field == "-u" || field == "--set-upstream":
			// Recording the upstream changes nothing about what is pushed or where.
			continue
		case strings.HasPrefix(field, "-"):
			// Every other option is refused, among them --all, --mirror, --tags, --repo, --force,
			// --delete and --receive-pack: each changes what is pushed, where, or how.
			option, _, _ := strings.Cut(field, "=")
			return "it sets the option " + option + " of git push"
		}
		positional = append(positional, field)
	}
	switch {
	case len(positional) == 0:
		// git push alone: git config decides the remote and the refs, and pushConfigRefusal reads it.
		return ""
	case positional[0] != "origin":
		// Skills is asked about the repository of origin, so another remote or a URL is refused.
		return "it pushes to a remote other than origin, or to a URL"
	case len(positional) > 2:
		// One push may update several branches, while Skills is asked about one.
		return "it names more than one refspec"
	case len(positional) == 1:
		// git push origin: git config decides the refs, and pushConfigRefusal reads it.
		return ""
	}
	return refspecRefusal(positional[1], branch)
}

// refspecRefusal answers why refspec could change anything but branch, or "" when it sends the
// commits of the branch checked out to the branch of the same name.
func refspecRefusal(refspec, branch string) string {
	ownRef := func(ref string) bool { return ref == branch || ref == "refs/heads/"+branch }
	source, destination, named := strings.Cut(refspec, ":")
	switch {
	case strings.HasPrefix(refspec, "+"):
		// A leading + forces the update and can drop commits on the remote.
		return "its refspec forces the push"
	case source != "HEAD" && !ownRef(source):
		// Another source sends other commits, or with an empty source deletes the remote branch.
		return "its refspec sends something other than the branch checked out, " + branch
	case named && !ownRef(destination):
		// The commits of this branch would land on a branch Skills was not asked about.
		return "its refspec sends the commits to a branch other than " + branch
	}
	return ""
}

// pushConfigRefusal reads the git config of dir that decides what a push sends without naming it,
// and where, and answers why a push of branch could send something else, or "" when it cannot.
// It refuses on what the command text does not show: a planted remote.origin.push makes git push
// send any refspec, a second push URL sends the push to another repository as well, and the other
// keys send the push to another remote or push other branches.
func pushConfigRefusal(ctx context.Context, dir, branch string) (string, error) {
	// origin may have more than one push URL, from several remote.origin.pushurl values or, without
	// any, several remote.origin.url values, and git push then pushes to every one of them. Skills is
	// asked about the repository of the first URL only, so a second one would get the push unasked.
	urls, err := exec.CommandContext(ctx, "git", "-C", dir, "remote", "get-url", "--push", "--all", "origin").Output() // #nosec G204 -- fixed git subcommand on the session's directory
	if err != nil {
		return "", fmt.Errorf("read the push URLs of origin in %s: %w", dir, err)
	}
	if count := len(strings.Split(strings.TrimSpace(string(urls)), "\n")); count > 1 {
		// The URLs are not repeated, since one may carry a token.
		return fmt.Sprintf("git config gives origin %d push URLs, and git push pushes to all of them while Skills is asked about the first", count), nil
	}
	out, err := exec.CommandContext(ctx, "git", "-C", dir, "config", "-z", "--get-regexp", // #nosec G204 -- fixed git subcommand on the session's directory
		`^(remote\.origin\.(push|mirror)|remote\.pushdefault|push\.default|branch\..*\.(remote|pushremote))$`).Output()
	var exitErr *exec.ExitError
	switch {
	case errors.As(err, &exitErr) && exitErr.ExitCode() == 1:
		// git config exits 1 when no key matches: nothing in the config changes the push.
		return "", nil
	case err != nil:
		return "", fmt.Errorf("read the git config of %s: %w", dir, err)
	}
	// Each entry is the key, a newline and the value, ended by a NUL. git gives the section and
	// the variable in lower case and the branch name as it is.
	for _, entry := range strings.Split(strings.TrimSuffix(string(out), "\x00"), "\x00") {
		key, value, _ := strings.Cut(entry, "\n")
		switch {
		case key == "remote.origin.push":
			return "git config sets remote.origin.push, which makes git push send refs the command does not name", nil
		case key == "remote.origin.mirror" && value != "false":
			return "git config sets remote.origin.mirror, which makes git push mirror every ref", nil
		case key == "push.default" && value != "simple" && value != "current":
			// simple and current push the branch checked out to the branch of the same name; the
			// others may push other branches or to another name.
			return "git config sets push.default to " + value + ", which may push other branches than " + branch, nil
		case (key == "remote.pushdefault" || key == "branch."+branch+".pushremote" || key == "branch."+branch+".remote") &&
			value != "origin":
			// These choose the remote of a push that names none. The value is not repeated, since a
			// remote may be a URL that carries a token.
			return "git config sends a push of " + branch + " to a remote other than origin", nil
		}
	}
	return "", nil
}

// defaultBranchRef is the remote-tracking ref of origin's default branch that a clone records. It is
// named in full, because a local branch or tag named origin/HEAD would take precedence over the
// short name.
const defaultBranchRef = "refs/remotes/origin/HEAD"

// agentConfigChanges lists the paths that the commits of HEAD change since it left origin's default
// branch, the merge base of the two, and that are agent configuration. Without a merge base the
// changes cannot be told apart from the default branch's own, so that is an error.
func agentConfigChanges(ctx context.Context, dir string) ([]string, error) {
	// --no-renames lists both paths of a rename, since moving a file away also changes what an
	// agent reads; -z keeps git from quoting a path with other than ASCII letters, which would hide
	// a folder such as .claude behind a quote.
	out, err := exec.CommandContext(ctx, "git", "-C", dir, "diff", "-z", "--no-renames", "--name-only", // #nosec G204 -- fixed git subcommand on the session's directory
		defaultBranchRef+"...HEAD", "--").Output()
	if err != nil {
		return nil, fmt.Errorf("list the changes of this branch against the default branch of origin (%s) in %s: %w",
			defaultBranchRef, dir, err)
	}
	var paths []string
	for _, path := range strings.Split(string(out), "\x00") {
		if isAgentConfigPath(path) {
			paths = append(paths, path)
		}
	}
	return paths, nil
}

// agentConfigDirectories are the folders that are agent configuration at any depth, with every
// file in them, and agentConfigFileNames the file names that are agent configuration in any
// folder, both in lower case. They are the lists of AgentConfigPathMatcher in the API, which lists
// these paths for the person who approves a pull request.
var (
	agentConfigDirectories = map[string]bool{".agents": true, ".claude": true, ".skills": true, ".codex": true}
	agentConfigFileNames   = map[string]bool{"agents.md": true, "claude.md": true, "claude.local.md": true, ".mcp.json": true}
)

// isAgentConfigPath reports whether path, relative to the repository root, is agent configuration,
// as AgentConfigPathMatcher of the API decides it: the top-level .github folder, a folder of
// agentConfigDirectories at any depth, or a file of agentConfigFileNames, compared ignoring case,
// because a checkout on a file system that ignores case reads a differently cased file as the
// same one.
func isAgentConfigPath(path string) bool {
	if path == "" {
		return false
	}
	segments := strings.Split(strings.ToLower(path), "/")
	// Only the top-level .github holds the workflows and the repository's GitHub settings.
	if segments[0] == ".github" {
		return true
	}
	// A folder of agent configuration counts at any depth, the folder itself included, since a
	// link of that name makes every file it points at agent configuration.
	for _, segment := range segments {
		if agentConfigDirectories[segment] {
			return true
		}
	}
	return agentConfigFileNames[segments[len(segments)-1]]
}

// originRepository is the GitHub repository, owner/name in lower case, that a push from dir goes
// to: the push URL of its origin remote. The URL itself never leaves this function, because it may
// carry a token as its user or password.
func originRepository(ctx context.Context, dir string) (string, error) {
	out, err := exec.CommandContext(ctx, "git", "-C", dir, "remote", "get-url", "--push", "origin").Output() // #nosec G204 -- fixed git subcommand on the session's directory
	if err != nil {
		return "", fmt.Errorf("read the origin remote of %s: %w", dir, err)
	}
	// NormalizeRemote drops the user, the password, the port and ".git", and answers host/path,
	// or "" for a remote Skills would not accept.
	segments := strings.Split(seed.NormalizeRemote(string(out)), "/")
	if len(segments) < 3 {
		return "", fmt.Errorf("the origin remote of %s names no repository", dir)
	}
	// GitHub names a repository by its last two path segments, owner and name. A clone through a
	// local git proxy may put a prefix of its own before them, which this leaves out.
	return strings.Join(segments[len(segments)-2:], "/"), nil
}

func guardReason(ctx context.Context, checkout *delivery.Checkout, in hookInput, stderr io.Writer) string {
	var manifest *delivery.Manifest
	d, err := delivery.Open(ctx, checkout, false)
	if err == nil {
		var active *delivery.Release
		active, _, err = d.ActiveRelease()
		if active != nil {
			manifest = &active.Manifest
		}
	}
	if manifest == nil && !readOnlyTools[in.ToolName] {
		state, stateErr := checkout.LoadState()
		if stateErr != nil {
			_, _ = fmt.Fprintln(stderr, "oba skills hook:", stateErr)
		}
		// Summary advises oba skills sync on a laptop and a new session in a cloud run, where this
		// guard refuses oba skills sync too.
		reason := delivery.Summary(checkout, delivery.Outcome{State: delivery.StateNone}, state)
		if err != nil {
			reason += " (" + err.Error() + ")"
		}
		return reason
	}
	if !editTools[in.ToolName] {
		return ""
	}
	path := toolPath(in.ToolInput)
	if path == "" {
		return ""
	}
	if !filepath.IsAbs(path) {
		path = filepath.Join(checkout.Root, path)
	}
	if protectedPath(checkout, manifest, path) {
		return proposeMessage
	}
	return ""
}

func toolPath(input map[string]any) string {
	for _, key := range []string{"file_path", "notebook_path"} {
		if value, ok := input[key].(string); ok && value != "" {
			return value
		}
	}
	return ""
}

// protectedPath reports whether an edit of path would change Skills' output: a delivered path,
// the release record, or anything that lands below .skills/ once links are followed.
func protectedPath(checkout *delivery.Checkout, manifest *delivery.Manifest, path string) bool {
	skillsDir := filepath.Join(checkout.Root, ".skills")
	for _, candidate := range []string{filepath.Clean(path), resolved(path)} {
		rel, err := filepath.Rel(checkout.Root, candidate)
		if err != nil || rel == ".." || strings.HasPrefix(rel, ".."+string(filepath.Separator)) {
			continue
		}
		slash := filepath.ToSlash(rel)
		if candidate == skillsDir || strings.HasPrefix(candidate, skillsDir+string(filepath.Separator)) {
			return true
		}
		if strings.EqualFold(slash, delivery.ReleaseRecordPath) || (manifest != nil && manifest.Delivers(slash)) {
			return true
		}
	}
	return false
}

// resolved follows the links of path, or of its directory when path does not exist yet.
func resolved(path string) string {
	if real, err := filepath.EvalSymlinks(path); err == nil {
		return real
	}
	if dir, err := filepath.EvalSymlinks(filepath.Dir(path)); err == nil {
		return filepath.Join(dir, filepath.Base(path))
	}
	return filepath.Clean(path)
}

func samePath(a, b string) bool {
	return filepath.Clean(a) == filepath.Clean(b) || resolved(a) == resolved(b)
}

// refuse refuses the tool call for reason. The refusal is the JSON decision on w; when that write
// fails, Claude Code would read no decision and run the call, so the hook then names the reason on
// stderr and exits 2, which blocks the call as well.
func refuse(w, stderr io.Writer, reason string) error {
	if err := deny(w, reason); err != nil {
		// Exit status 2 blocks the call whether or not stderr takes the line, so a failure to write
		// it changes nothing.
		_, _ = fmt.Fprintf(stderr, "oba skills hook: %s (the refusal could not be written: %v)\n", reason, err)
		return &exitcode.Error{Code: 2}
	}
	return nil
}

func deny(w io.Writer, reason string) error {
	data, err := json.Marshal(map[string]any{"hookSpecificOutput": map[string]any{
		"hookEventName":            "PreToolUse",
		"permissionDecision":       "deny",
		"permissionDecisionReason": reason,
	}})
	if err != nil {
		return fmt.Errorf("encode the refusal: %w", err)
	}
	_, err = fmt.Fprintln(w, string(data))
	return err
}

// runDispatcher runs .agents/hooks/dispatch.sh of the checkout with the event, as the
// korurlabs/agents user-level launcher does, unless the session's project settings or the user
// settings run it already. A refusal of a guard (exit 2) comes through.
func runDispatcher(checkout *delivery.Checkout, in hookInput, raw []byte, w, stderr io.Writer) error {
	if checkout.Kind == delivery.NotRepository {
		return nil
	}
	script := filepath.Join(checkout.Root, ".agents", "hooks", "dispatch.sh")
	info, err := os.Stat(script)
	if err != nil || !info.Mode().IsRegular() || info.Mode().Perm()&0o111 == 0 {
		return nil
	}
	projectDir := os.Getenv("CLAUDE_PROJECT_DIR")
	if projectDir == "" {
		projectDir = in.Cwd
	}
	for _, settings := range []string{
		filepath.Join(projectDir, ".claude", "settings.json"),
		filepath.Join(projectDir, ".claude", "settings.local.json"),
	} {
		if mentions(settings, "dispatch.sh") {
			return nil
		}
	}
	if home, err := os.UserHomeDir(); err == nil {
		userSettings := install.ClaudeSettingsPath(install.Options{Home: home, ClaudeConfigDir: os.Getenv("CLAUDE_CONFIG_DIR")})
		if mentions(userSettings, userLauncher) {
			return nil
		}
	}
	run := exec.Command(script) // #nosec G204 -- the checkout's own hook dispatcher, as its settings would run it
	run.Dir = checkout.Root
	run.Stdin = bytes.NewReader(raw)
	run.Stdout = w
	run.Stderr = stderr
	run.Env = os.Environ()
	if os.Getenv("CLAUDE_PROJECT_DIR") == "" {
		run.Env = append(run.Env, "CLAUDE_PROJECT_DIR="+checkout.Root)
	}
	err = run.Run()
	var exitErr *exec.ExitError
	switch {
	case err == nil:
		return nil
	case errors.As(err, &exitErr) && exitErr.ExitCode() == 2:
		return &exitcode.Error{Code: 2}
	default:
		return hookFailed(stderr, fmt.Errorf("the hook dispatcher of %s failed: %w", checkout.Root, err))
	}
}

func mentions(path, text string) bool {
	data, err := os.ReadFile(path) // #nosec G304 G703 -- a settings file of the session or of the user
	return err == nil && bytes.Contains(data, []byte(text))
}
