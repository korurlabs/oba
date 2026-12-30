// Package capture turns one Claude Code hook event into the local queue the sender sends to
// Skills: the event with its per-session seq, the session's summary and facts, and the plan and
// handoff snapshots the event shows.
//
// A hook call must never get in Claude Code's way: it reads no network, prints nothing on
// stdout, and on tool events runs no git process of its own. Record queues every event it is
// given; the hook records only sessions of a checkout Skills recognises, so a session in another
// repository never reaches Skills.
package capture

import (
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
)

const (
	// senderRestartSeconds is the age at which a sender.started file without a token report
	// means the sender failed to report, which the token warning names.
	senderRestartSeconds = 30
	// SenderStartedFile is written by the hook each time it starts a sender.
	SenderStartedFile = "sender.started"
	// remoteSessionIDLimit is the most characters of the id of a session on the web that are
	// recorded, far above the length of a real id.
	remoteSessionIDLimit = 256
)

// rescanTools and rescanEvents trigger a look at the handoff directories the session's briefs
// named: a handoff can be written by a shell command (a heredoc, sed, cp), which names no file.
var (
	rescanTools  = map[string]bool{"Bash": true, "Agent": true, "Task": true}
	rescanEvents = map[string]bool{subagentStop: true, stop: true}
)

// Decode parses the hook event Claude Code passes on stdin. Numbers keep their digits.
func Decode(raw []byte) (map[string]any, error) {
	var value any
	if err := decodeNumbers(raw, &value); err != nil {
		return nil, fmt.Errorf("the event on stdin is not JSON: %w", err)
	}
	in, ok := value.(map[string]any)
	if !ok {
		return nil, errors.New("the event is not a JSON object")
	}
	return in, nil
}

// Record queues one hook event for Skills; the caller has checked that Skills recognises the event's
// checkout. remote is the git remote by which it did, which the session is reported with; ""
// records none. now stamps the event. Problems that cost a part of the record but not the event
// (a snapshot, a git call) go to warnings as one line each; an error means the event was not
// queued.
func Record(in map[string]any, remote string, now time.Time, warnings io.Writer) (queued bool, err error) {
	warn := func(format string, args ...any) {
		_, _ = fmt.Fprintf(warnings, "skills recorder: "+format+"\n", args...)
	}
	sessionID := SessionIDOf(in)
	if sessionID == "" {
		return false, errors.New("the event has no session_id")
	}
	if !delivery.ValidSessionID(sessionID) {
		return false, fmt.Errorf("the session id %q is not valid", sessionID)
	}
	cwd, err := EventDir(in)
	if err != nil {
		return false, err
	}
	root, err := mainCheckout(cwd, warn)
	if err != nil {
		return false, err
	}
	if root == "" {
		return false, fmt.Errorf("%s is not inside a git repository", cwd)
	}

	event := eventFrom(in, now.UTC().Format(isoSeconds))
	name := stringOf(event["event"])
	if branchEvents[name] {
		where := ExistingDir(cwd)
		if where == "" {
			where = root
		}
		if branch := git(where, warn, "rev-parse", "--abbrev-ref", "HEAD"); branch != "" {
			event["branch"] = branch
		}
	}
	if model := eventModel(in); model != "" {
		event["model"] = model
	}
	if name == sessionStart {
		// A session on the web carries its own id, which links the recording to the run that made
		// it, also when the run ends before its last events reach Skills. It is cut to
		// remoteSessionIDLimit, so that an absurd value cannot make Skills refuse the batch as too
		// large, a refusal on which the sender parks the session.
		if remoteID := strings.TrimSpace(os.Getenv(machine.EnvRemoteSessionID)); remoteID != "" {
			event["remote_session_id"] = cutRunes(remoteID, remoteSessionIDLimit)
		}
	}
	if err := enqueue(sessionID, event, in, cwd, root, remote, now, warn); err != nil {
		return false, fmt.Errorf("not queued for Skills: %w", err)
	}
	if name == sessionStart {
		if err := tokenWarning(sessionID, now, warn); err != nil {
			warn("the sender's token state is unknown: %v", err)
		}
	}
	return true, nil
}

// EventDir is the session's directory: the event's cwd, else CLAUDE_PROJECT_DIR, else the
// hook's own working directory.
func EventDir(in map[string]any) (string, error) {
	if value := in["cwd"]; truthy(value) {
		cwd, ok := value.(string)
		if !ok {
			return "", errors.New("the event's cwd is not a string")
		}
		return cwd, nil
	}
	if dir := os.Getenv("CLAUDE_PROJECT_DIR"); dir != "" {
		return dir, nil
	}
	wd, err := os.Getwd()
	if err != nil {
		return "", fmt.Errorf("read the working directory: %w", err)
	}
	return wd, nil
}

// enqueue adds the event to the session's queue with the next seq, under the session's lock,
// and brings the summary, the snapshots and session.json up to date.
func enqueue(sessionID string, event, in map[string]any, cwd, root, remote string, now time.Time, warn func(string, ...any)) error {
	stateDir, err := EnsureStateDir()
	if err != nil {
		return err
	}
	dir := SessionDir(stateDir, sessionID)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return fmt.Errorf("create %s: %w", dir, err)
	}
	unlock, err := LockSession(dir)
	if err != nil {
		return err
	}
	defer unlock()
	seq, err := lastSeq(filepath.Join(dir, EventsFile))
	if err != nil {
		return err
	}
	event["seq"] = seq + 1
	if err := apply(dir, sessionID, event, in, cwd, root, now, warn); err != nil {
		return err
	}
	return updateSession(dir, sessionID, event, in, cwd, root, remote, warn)
}

// apply appends the event, snapshots its handoffs and plans and writes summary.json. The caller
// holds the session's lock.
func apply(dir, sessionID string, event, in map[string]any, cwd, root string, now time.Time, warn func(string, ...any)) error {
	summary, err := loadSummary(dir, sessionID, warn)
	if err != nil {
		return err
	}
	if err := appendEvent(dir, event); err != nil {
		return err
	}
	name, tool := stringOf(event["event"]), stringOf(event["tool_name"])
	if name == postToolUse && writeTools[tool] {
		if _, err := snapshotHandoff(dir, stringOf(event["file_path"]), cwd); err != nil {
			warn("handoff %s not snapshotted: %v", stringOf(event["file_path"]), err)
		}
	}
	summary = fold(summary, event, sessionID)
	if _, err := snapshotPlan(dir, in, root, cwd, summary.StartedAt, now, warn); err != nil {
		warn("plan not captured: %v", err)
	}
	rescan := rescanEvents[name] || (isPostEvent(name) && rescanTools[tool])
	if rescan && len(summary.BriefedFeatures) > 0 {
		since := ""
		if summary.StartedAt != nil {
			since = *summary.StartedAt
		}
		addFeatures(summary, refreshHandoffs(dir, root, summary.BriefedFeatures, since, warn))
	}
	return writeJSON(filepath.Join(dir, SummaryFile), summary)
}

// tokenWarning warns once per session, on SessionStart, when the sender reported that it has no
// usable token or never reported at all, so the session is recorded on this machine only. A cloud
// run holds no token, so its warning names the network secret of the environment instead.
func tokenWarning(sessionID string, now time.Time, warn func(string, ...any)) error {
	stateDir, err := delivery.RecorderStateDir()
	if err != nil {
		return err
	}
	marker := filepath.Join(SessionDir(stateDir, sessionID), warnedFile)
	if _, err := os.Stat(marker); err == nil {
		return nil
	} else if !errors.Is(err, fs.ErrNotExist) {
		return fmt.Errorf("inspect %s: %w", marker, err)
	}
	var state map[string]any
	if _, err := readJSON(filepath.Join(stateDir, StateFile), &state); err != nil {
		// rule-10-no-op -- reason: a damaged state file says nothing about the token, as a missing one does not; the sender rewrites it.
		state = nil
	}
	token, reported := state["token"]
	if token == "ok" {
		return nil
	}
	if !reported || token == nil {
		info, err := os.Stat(filepath.Join(stateDir, SenderStartedFile))
		if err != nil || now.Sub(info.ModTime()) <= senderRestartSeconds*time.Second {
			return nil
		}
	}
	reason := fmt.Sprintf("the sender has not reported (see %s)", filepath.Join(stateDir, LogFile))
	if machine.Cloud() {
		warn("%s", cloudTokenWarning(token, reason))
	} else {
		switch token {
		case "missing":
			reason = "no SKILLS_RECORDER_TOKEN"
		case "refused":
			reason = "Skills refused SKILLS_RECORDER_TOKEN"
		}
		warn("%s: this session is recorded on this machine only and sent once a valid token is set "+
			"(kagi secrets set --personal --path /skills/recorder --from-file /dev/stdin, then enter SKILLS_RECORDER_TOKEN=<token> and Ctrl-D)", reason)
	}
	if err := os.WriteFile(marker, nil, 0o600); err != nil {
		return fmt.Errorf("write %s: %w", marker, err)
	}
	return nil
}

// cloudTokenWarning is the token warning of a cloud run for the sender's token state, with
// notReported as the reason when the sender did not report a refusal; a cloud run never reports a
// missing token. It names the Skills host machine chose, whose network secret is the one to fix;
// when the cloud marker leaves no host, the sender's log says why.
func cloudTokenWarning(token any, notReported string) string {
	host := client.Host(machine.APIURL())
	if host == "" {
		return notReported + ": this session is recorded on this machine only and sent once the sender reaches Skills"
	}
	reason := notReported
	if token == "refused" {
		reason = client.RefusedNetworkSecret(host)
	}
	return reason + ": this session is recorded on this machine only and sent once Skills accepts the network secret (" +
		client.FixNetworkSecret(host) + ")"
}
