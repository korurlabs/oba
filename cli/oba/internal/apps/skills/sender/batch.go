package sender

import (
	"bufio"
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/korurlabs/oba-cli/internal/apps/skills/capture"
	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/redact"
	"github.com/korurlabs/oba-cli/internal/apps/skills/seed"
)

// What one batch may carry. The server refuses bodies over 4 MiB; bodyBudget stays well below,
// so JSON escaping never tips a batch over.
const (
	batchEvents     = 500
	batchHandoffs   = 50
	batchPlans      = 20
	bodyBudget      = 3_500_000
	handoffLimit    = 200_000
	lostEvent       = "RecorderLostLine"
	sessionPlanFile = "session.md"
	sessionPlanMeta = "session.json"
	specPlanDir     = "files/"
)

// summaryKeys are the keys of summary.json the ingest contract reads; the others stay on the
// machine.
var summaryKeys = []string{"title", "session_title", "first_prompt", "started_at", "last_event_at", "ended", "cwd",
	"branch", "ticket", "features", "briefed_features", "event_count"}

var (
	configReleaseStates = map[string]bool{"FRESH": true, "CACHED": true, "STALE": true, "NONE": true, "UNVERIFIED": true}
	configDeliveredBy   = map[string]bool{"LAUNCHER": true, "HOOK": true}
	// planSources are the plan sources Skills records for the plan of a session.
	planSources = map[string]bool{"PLAN_MODE": true, "MESSAGE": true}
	sha256Hex   = regexp.MustCompile(`^[0-9a-fA-F]{64}$`)
)

// queuedEvent is one line of events.jsonl, sent as it was written.
type queuedEvent struct {
	seq int64
	raw json.RawMessage
}

type repository struct {
	RemoteURL string  `json:"remoteUrl"`
	Name      *string `json:"name"`
}

type machine struct {
	MachineName       any `json:"machineName"`
	ClaudeCodeVersion any `json:"claudeCodeVersion"`
	Account           any `json:"account"`
}

type handoff struct {
	Path       string `json:"path"`
	Content    string `json:"content"`
	CapturedAt string `json:"capturedAt"`
}

type plan struct {
	Kind       string  `json:"kind"`
	Source     string  `json:"source"`
	Path       *string `json:"path"`
	Content    string  `json:"content"`
	CapturedAt string  `json:"capturedAt"`
}

// batch is the body of POST /skills/ingest/batches.
type batch struct {
	SessionID  string            `json:"sessionId"`
	Repository repository        `json:"repository"`
	Machine    machine           `json:"machine"`
	Summary    map[string]any    `json:"summary"`
	Events     []json.RawMessage `json:"events"`
	Handoffs   []handoff         `json:"handoffs"`
	Plans      []plan            `json:"plans"`
	Usage      map[string]any    `json:"usage,omitempty"`
	seqs       []int64
}

// snapshot is a handoff or plan file and the modification time Skills acknowledges it by.
type snapshot struct {
	rel     string
	mtimeNs int64
}

// carried is what a batch holds beside its events, recorded in the cursor once Skills takes it.
type carried struct {
	handoffs []snapshot
	plans    []snapshot
	usageRaw []byte
}

// queuedEventOf is the event of one queue line; ok is false when the line is not a JSON object
// with an integer seq of at least 1.
func queuedEventOf(line []byte) (queuedEvent, bool) {
	line = bytes.TrimRight(line, "\r\n")
	if !utf8.Valid(line) {
		return queuedEvent{}, false
	}
	var event map[string]any
	if err := decodeNumbers(line, &event); err != nil || event == nil {
		return queuedEvent{}, false
	}
	number, ok := event["seq"].(json.Number)
	if !ok {
		return queuedEvent{}, false
	}
	seq, err := strconv.ParseInt(number.String(), 10, 64)
	if err != nil || seq < 1 {
		return queuedEvent{}, false
	}
	return queuedEvent{seq: seq, raw: json.RawMessage(line)}, true
}

// pendingEvents are the queued events with a seq above after, in queue order, at most limit. A
// last line without its newline is still being written and waits for the next round. A complete
// line that is no event is quarantined first, because Skills acknowledges only up to the first
// missing seq and would never get past it.
func (s *run) pendingEvents(dir string, after int64, limit int, repaired bool) ([]queuedEvent, error) {
	file, size, err := openEvents(dir)
	if errors.Is(err, fs.ErrNotExist) {
		// rule-10-no-op -- reason: a session directory without events.jsonl (being created by the hook, or pruned) has no events to send.
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	defer func() { _ = file.Close() }()
	reader := bufio.NewReader(io.LimitReader(file, size))
	var events []queuedEvent
	for {
		line, err := reader.ReadBytes('\n')
		if errors.Is(err, io.EOF) {
			return events, nil
		}
		if err != nil {
			return nil, fmt.Errorf("read %s: %w", file.Name(), err)
		}
		event, ok := queuedEventOf(line)
		if !ok {
			if !repaired {
				moved, err := s.quarantineInvalidLines(dir)
				if err != nil {
					return nil, err
				}
				if moved > 0 {
					return s.pendingEvents(dir, after, limit, true)
				}
			}
			s.log("%s: an event line is not JSON, skipped", dir)
			continue
		}
		if event.seq <= after {
			continue
		}
		events = append(events, event)
		if len(events) >= limit {
			return events, nil
		}
	}
}

// openEvents opens events.jsonl and reads its size under the session's lock. The hook appends an
// event and writes the plan and handoff snapshots it shows under that lock, so every event within
// that size has its snapshots on disk and leaves in the same batch as they do; an event appended
// later waits for the next round. Without the lock a plan could go out only with a later event.
func openEvents(dir string) (*os.File, int64, error) {
	unlock, err := capture.LockSession(dir)
	if err != nil {
		return nil, 0, err
	}
	defer unlock()
	file, err := os.Open(filepath.Join(dir, capture.EventsFile)) // #nosec G304 -- fixed name in the session's queue directory
	if err != nil {
		return nil, 0, err
	}
	info, err := file.Stat()
	if err != nil {
		_ = file.Close()
		return nil, 0, fmt.Errorf("read %s: %w", file.Name(), err)
	}
	return file, info.Size(), nil
}

// quarantineInvalidLines moves every complete line of events.jsonl that is no event to
// events.invalid.jsonl, and puts a lost event in place of each seq the moved lines leave missing
// between the events around them, so the session's seqs stay gapless and Skills' acknowledgement
// moves past the loss. Invalid lines after the last event leave no gap: the hook numbers the next
// event after the last valid one. It holds the session's lock, which the hook takes for every
// append, and returns the number of lines moved.
func (s *run) quarantineInvalidLines(dir string) (int, error) {
	unlock, err := capture.LockSession(dir)
	if err != nil {
		return 0, err
	}
	defer unlock()
	path := filepath.Join(dir, capture.EventsFile)
	data, err := os.ReadFile(path) // #nosec G304 -- fixed name in the session's queue directory
	if errors.Is(err, fs.ErrNotExist) {
		return 0, nil
	}
	if err != nil {
		return 0, fmt.Errorf("read %s: %w", path, err)
	}
	end := bytes.LastIndexByte(data, '\n') + 1
	complete, tail := data[:end], data[end:]
	var kept, invalid [][]byte
	var lastSeq int64
	lastAt := ""
	gap := false
	for _, line := range bytes.SplitAfter(complete, []byte("\n")) {
		if len(line) == 0 {
			continue
		}
		event, ok := queuedEventOf(line)
		if !ok {
			invalid = append(invalid, line)
			gap = true
			continue
		}
		at := atOf(event.raw)
		if gap {
			fill := lastAt
			if fill == "" {
				fill = at
			}
			if fill == "" {
				fill = iso(s.now())
			}
			for seq := lastSeq + 1; seq < event.seq; seq++ {
				lost, err := encodeCompact(struct {
					Seq   int64  `json:"seq"`
					At    string `json:"at"`
					Event string `json:"event"`
				}{seq, fill, lostEvent})
				if err != nil {
					return 0, err
				}
				kept = append(kept, append(lost, '\n'))
			}
			gap = false
		}
		kept = append(kept, line)
		lastSeq = max(lastSeq, event.seq)
		if at != "" {
			lastAt = at
		}
	}
	if len(invalid) == 0 {
		return 0, nil
	}
	invalidPath := filepath.Join(dir, invalidLinesFile)
	out, err := os.OpenFile(invalidPath, os.O_WRONLY|os.O_APPEND|os.O_CREATE, 0o600) // #nosec G304 -- fixed name in the session's queue directory
	if err != nil {
		return 0, fmt.Errorf("open %s: %w", invalidPath, err)
	}
	_, writeErr := out.Write(bytes.Join(invalid, nil))
	closeErr := out.Close()
	if err := errors.Join(writeErr, closeErr); err != nil {
		return 0, fmt.Errorf("write %s: %w", invalidPath, err)
	}
	if err := writeAtomic(path, append(bytes.Join(kept, nil), tail...)); err != nil {
		return 0, err
	}
	s.log("%s: %d event lines are not JSON events, moved to %s", dir, len(invalid), invalidLinesFile)
	return len(invalid), nil
}

// atOf is the event's `at` when it is a non-empty string.
func atOf(raw json.RawMessage) string {
	var event struct {
		At any `json:"at"`
	}
	if err := json.Unmarshal(raw, &event); err != nil {
		return ""
	}
	at, _ := event.At.(string)
	return at
}

// changedSnapshots lists the files below base (paths with forward slashes) whose modification
// time is not the one Skills acknowledged. Temporary files are skipped, and so is any file skip
// names.
func changedSnapshots(base string, sent map[string]int64, skip func(rel string) bool) ([]snapshot, error) {
	var found []snapshot
	err := filepath.WalkDir(base, func(path string, entry fs.DirEntry, err error) error {
		if err != nil {
			if errors.Is(err, fs.ErrNotExist) {
				return nil
			}
			return err
		}
		if entry.IsDir() || strings.Contains(entry.Name(), ".tmp-") {
			return nil
		}
		rel, err := filepath.Rel(base, path)
		if err != nil {
			return err
		}
		rel = filepath.ToSlash(rel)
		if skip != nil && skip(rel) {
			return nil
		}
		info, err := os.Stat(path)
		if err != nil {
			// rule-10-no-op -- reason: a snapshot replaced or removed while the directory is read is taken in the next round.
			return nil
		}
		mtime := info.ModTime().UnixNano()
		if previous, ok := sent[rel]; !ok || previous != mtime {
			found = append(found, snapshot{rel: rel, mtimeNs: mtime})
		}
		return nil
	})
	return found, err
}

// changedHandoffs are the handoff snapshots Skills does not hold in this version, by path, at
// most limit.
func changedHandoffs(dir string, sent map[string]int64, limit int) ([]snapshot, error) {
	found, err := changedSnapshots(filepath.Join(dir, "handoffs"), sent, nil)
	sort.Slice(found, func(i, j int) bool { return found[i].rel < found[j].rel })
	return found[:min(len(found), limit)], err
}

// changedPlans are the plan snapshots Skills does not hold in this version, in capture order (by
// modification time), at most limit. plans/session.json describes session.md and is no plan.
func changedPlans(dir string, sent map[string]int64, limit int) ([]snapshot, error) {
	found, err := changedSnapshots(filepath.Join(dir, "plans"), sent, func(rel string) bool { return rel == sessionPlanMeta })
	sort.Slice(found, func(i, j int) bool {
		if found[i].mtimeNs != found[j].mtimeNs {
			return found[i].mtimeNs < found[j].mtimeNs
		}
		return found[i].rel < found[j].rel
	})
	return found[:min(len(found), limit)], err
}

// binaryFirstBytes is how far into a file git looks for a NUL byte to judge it binary:
// FIRST_FEW_BYTES of buffer_is_binary,
// https://github.com/git/git/blob/77904e546de3bd940621092ecec47a88d0cede5d/xdiff-interface.c#L198-L204
const binaryFirstBytes = 8000

// errBinary is the error of a snapshot that is a binary file, such as an image kept beside the
// notes of a handoff directory. Skills stores snapshots as PostgreSQL text, which cannot hold
// U+0000, so one such file would make it fail the whole batch.
var errBinary = errors.New("a binary file (it holds a NUL byte)")

// readText reads a snapshot as text; bytes that are not UTF-8 become U+FFFD, one for each byte. A
// file with a NUL byte is binary and gives errBinary. As in git, the first 8000 bytes decide most
// files without reading a large image or video to its end; the rest is checked as well, because
// Skills cannot store a NUL byte anywhere.
func readText(path string) (string, error) {
	file, err := os.Open(path) // #nosec G304 -- a snapshot in the session's queue directory
	if err != nil {
		return "", err
	}
	defer func() { _ = file.Close() }()
	reader := bufio.NewReaderSize(file, binaryFirstBytes)
	head, err := reader.Peek(binaryFirstBytes)
	if err != nil && !errors.Is(err, io.EOF) {
		return "", err
	}
	if bytes.IndexByte(head, 0) >= 0 {
		return "", errBinary
	}
	data, err := io.ReadAll(reader)
	if err != nil {
		return "", err
	}
	if bytes.IndexByte(data[len(head):], 0) >= 0 {
		return "", errBinary
	}
	if utf8.Valid(data) {
		return string(data), nil
	}
	var b strings.Builder
	for len(data) > 0 {
		r, size := utf8.DecodeRune(data)
		b.WriteRune(r)
		data = data[size:]
	}
	return b.String(), nil
}

// sendable redacts the whole content before it is cut to limit, so a secret that straddles the
// limit is never sent half masked.
func sendable(content string, limit int) string {
	content = redact.Text(content)
	if len(content) <= limit {
		return content
	}
	count := 0
	for i := range content {
		if count == limit {
			return content[:i]
		}
		count++
	}
	return content
}

func handoffOf(dir string, item snapshot) (handoff, error) {
	content, err := readText(filepath.Join(dir, "handoffs", filepath.FromSlash(item.rel)))
	if err != nil {
		return handoff{}, err
	}
	return handoff{Path: item.rel, Content: sendable(content, handoffLimit), CapturedAt: iso(time.Unix(0, item.mtimeNs))}, nil
}

// planOf is the plan entry of a snapshot; ok is false when the snapshot is not one Skills accepts,
// which would make it refuse the whole batch.
func planOf(dir string, item snapshot) (entry plan, ok bool, err error) {
	base := filepath.Join(dir, "plans")
	switch {
	case item.rel == sessionPlanFile:
		var meta map[string]any
		if _, err := readJSON(filepath.Join(base, sessionPlanMeta), &meta); err != nil {
			return plan{}, false, err
		}
		source, _ := meta["source"].(string)
		if !planSources[source] {
			return plan{}, false, nil
		}
		entry = plan{Kind: "SESSION", Source: source}
	case strings.HasPrefix(item.rel, specPlanDir) && capture.ValidPlanPath(strings.TrimPrefix(item.rel, specPlanDir)):
		path := strings.TrimPrefix(item.rel, specPlanDir)
		entry = plan{Kind: "SPEC", Source: "FILE", Path: &path}
	default:
		return plan{}, false, nil
	}
	content, err := readText(filepath.Join(base, filepath.FromSlash(item.rel)))
	if err != nil {
		return plan{}, false, err
	}
	entry.Content = sendable(content, capture.PlanContentLimit)
	entry.CapturedAt = iso(time.Unix(0, item.mtimeNs))
	return entry, true, nil
}

// readUsage is the session's usage file: its bytes, and the usage to send, nil when the file
// holds no capture time or no window. A damaged file is removed; the status line writes a new one.
func (s *run) readUsage(sessionID string) ([]byte, map[string]any) {
	path := capture.UsagePath(s.stateDir, sessionID)
	raw, err := os.ReadFile(path) // #nosec G304 -- the status line's usage file in the state directory
	if errors.Is(err, fs.ErrNotExist) {
		return nil, nil
	}
	var data map[string]any
	if err == nil {
		err = decodeNumbers(raw, &data)
	}
	if err != nil {
		s.log("%s unreadable, removed: %v", path, err)
		if err := removeFile(path); err != nil {
			s.log("%s not removed: %v", path, err)
		}
		return nil, nil
	}
	usage := map[string]any{}
	for _, key := range []string{"capturedAt", "fiveHour", "sevenDay"} {
		if value, ok := data[key]; ok && value != nil {
			usage[key] = value
		}
	}
	if !truthy(usage["capturedAt"]) || (!truthy(usage["fiveHour"]) && !truthy(usage["sevenDay"])) {
		return raw, nil
	}
	return raw, usage
}

// truthy is JSON's value judged as the status line's optional fields are: null, false, zero and
// an empty string, list or object count as absent.
func truthy(v any) bool {
	switch value := v.(type) {
	case nil:
		return false
	case bool:
		return value
	case string:
		return value != ""
	case json.Number:
		f, err := value.Float64()
		return err != nil || f != 0
	case []any:
		return len(value) > 0
	case map[string]any:
		return len(value) > 0
	}
	return true
}

// readConfigRelease is summary.configRelease: the release `oba skills hook session-start` reported for
// the session. Without the report no release was verified, so the state is NONE. A report that
// cannot be read is UNVERIFIED, an unknown state UNVERIFIED and an unknown delivery null: that is
// what Skills stores for them, and sending them as read could make Skills refuse the whole batch.
func (s *run) readConfigRelease(dir, sessionID string) map[string]any {
	report := map[string]any{"number": nil, "manifestSha256": nil, "state": "NONE", "deliveredBy": nil}
	path := filepath.Join(dir, configReleaseFile)
	var value any
	found, err := readJSON(path, &value)
	if err == nil && !found {
		return report
	}
	data, isObject := value.(map[string]any)
	if err != nil || !isObject {
		reason := "not a JSON object"
		if err != nil {
			reason = err.Error()
		}
		s.reportOnce(sessionID, "config-release", fmt.Sprintf("%s unreadable, reported as UNVERIFIED: %s", path, reason))
		report["state"] = "UNVERIFIED"
		return report
	}
	state, _ := data["state"].(string)
	if !configReleaseStates[state] {
		state = "UNVERIFIED"
	}
	report["state"] = state
	if deliveredBy, _ := data["deliveredBy"].(string); configDeliveredBy[deliveredBy] {
		report["deliveredBy"] = deliveredBy
	}
	sha, _ := data["manifestSha256"].(string)
	sha = strings.TrimSpace(sha)
	number, isNumber := data["number"].(json.Number)
	n, numberErr := strconv.ParseInt(number.String(), 10, 64)
	if state != "NONE" && isNumber && numberErr == nil && n >= 1 && sha256Hex.MatchString(sha) {
		report["number"] = n
		report["manifestSha256"] = strings.ToLower(sha)
	}
	return report
}

// unlisted is why a session whose repository the list does not hold is not sent. It names neither
// the remote nor its host: an unlisted remote stays on the machine, the log included.
const unlisted = "no remote of it is on the organization's repository list, as recorded or with its ssh host alias resolved; " +
	"it stays queued until its repository is listed"

// unresolvedAlias is why a session is not sent when ssh could not resolve the host alias of its
// recorded remote, so the sender cannot tell whether the host it stands for is on the list. Like
// unlisted it names neither the remote nor its host.
const unresolvedAlias = "ssh could not resolve the host alias of its recorded remote, so it is not known whether its repository is listed; " +
	"it stays queued"

// repositoryOf is the session's repository as Skills is asked about it, or why the session is not
// sent. Only a remote on the cached repository list leaves the machine, so the sender is the last
// gate for what a hook recorded, whichever release recorded it.
//
// A recorded remote is matched as recognition matches a checkout's remote and sent in the form
// the list holds: as recorded when the list holds that, which keeps a host that ssh config maps
// to another one, such as github.com to ssh.github.com, else with its ssh host alias resolved, as
// an older release recorded origin with its alias. Without a recorded remote, the session's
// checkout is recognised as the hook recognises it, never by origin alone, which in a fork is
// the developer's own repository. Without a cached list nothing is sent.
func (s *run) repositoryOf(session, summary map[string]any) (*repository, string) {
	list, err := delivery.LoadRepositoryList()
	if err != nil {
		return nil, "the repository list is unreadable, it stays queued: " + err.Error()
	}
	if len(list.Remotes) == 0 {
		return nil, "no repository list is cached yet; it stays queued until oba skills sync fetches one"
	}
	recorded, _ := session["remoteUrl"].(string)
	var remote string
	if recorded != "" {
		request, _, warning, ok := delivery.ListedRemote(list, recorded, s.resolver)
		if !ok {
			if s.aliasUnresolved(recorded, warning) {
				return nil, unresolvedAlias
			}
			return nil, unlisted
		}
		remote = request
	} else {
		request, reason := recognizedRemote(session, summary)
		if request == "" {
			return nil, reason
		}
		remote = request
	}
	name, _ := session["repositoryName"].(string)
	if name == "" {
		name = capture.RepositoryName(remote)
	}
	repo := &repository{RemoteURL: remote}
	if name != "" {
		repo.Name = &name
	}
	return repo, ""
}

// aliasUnresolved tells whether ssh could not resolve the host alias of the recorded remote in
// this run. The resolver warns only on its first lookup of a host, so the host is kept for the
// later sessions and rounds that ask about it. The warning is not logged: it names the remote.
func (s *run) aliasUnresolved(recorded, warning string) bool {
	_, host, _, isSSH := seed.SplitSSHRemote(seed.CleanRemote(strings.TrimSpace(recorded)))
	if !isSSH {
		return false
	}
	if warning != "" {
		s.unresolvedHosts[host] = true
	}
	return s.unresolvedHosts[host]
}

// recognizedRemote is the remote that puts the session's checkout on the repository list, found
// as the hook finds it, for a session whose hook recorded none; "" and the reason when there is
// none.
func recognizedRemote(session, summary map[string]any) (string, string) {
	cwd, _ := session["cwd"].(string)
	if cwd == "" {
		cwd, _ = summary["cwd"].(string)
	}
	where := capture.ExistingDir(cwd)
	if cwd == "" || where == "" {
		return "", "no remote is recorded and its directory is gone; it stays queued"
	}
	checkout, err := delivery.FindCheckout(where)
	if err != nil {
		return "", "no remote is recorded and its checkout cannot be recognised, it stays queued: " + err.Error()
	}
	request, _, err := checkout.Remotes()
	if err != nil {
		// rule-10-no-op -- reason: the error says only that no remote is listed, and names the checkout; unlisted says the same without it.
		return "", unlisted
	}
	return request, ""
}

// buildBatch is the next batch of a session. A nil batch with an empty reason means there is
// nothing to send; with a reason, the session cannot be sent now.
func (s *run) buildBatch(dir, sessionID string, cur *cursor) (*batch, *carried, string) {
	var summary, session map[string]any
	found, err := readJSON(filepath.Join(dir, capture.SummaryFile), &summary)
	if err == nil {
		_, err = readJSON(filepath.Join(dir, capture.SessionFile), &session)
	}
	if err != nil {
		return nil, nil, "unreadable: " + err.Error()
	}
	if !found || summary == nil {
		return nil, nil, "no summary yet"
	}
	if session == nil {
		session = map[string]any{}
	}
	events, err := s.pendingEvents(dir, cur.AcknowledgedSeq, batchEvents, false)
	if err != nil {
		return nil, nil, "events unreadable: " + err.Error()
	}
	usageRaw, usage := s.readUsage(sessionID)
	if len(events) == 0 && usage == nil {
		return nil, nil, ""
	}
	repo, reason := s.repositoryOf(session, summary)
	if repo == nil {
		return nil, nil, reason
	}
	what := &carried{}
	b := &batch{SessionID: sessionID, Repository: *repo, Events: []json.RawMessage{}, Handoffs: []handoff{}, Plans: []plan{}}
	for _, event := range events {
		b.Events = append(b.Events, event.raw)
		b.seqs = append(b.seqs, event.seq)
	}

	changed, err := changedHandoffs(dir, cur.Handoffs, batchHandoffs)
	if err != nil {
		s.log("%s: handoffs not listed: %v", sessionID, err)
	}
	for _, item := range changed {
		entry, err := handoffOf(dir, item)
		if errors.Is(err, errBinary) {
			// Skills cannot store it; it counts as sent and is looked at again only once it changes.
			s.reportOnce(sessionID, "binary:handoffs/"+item.rel, fmt.Sprintf("handoff %s is %v, not sent", item.rel, err))
			what.handoffs = append(what.handoffs, item)
			continue
		}
		if err != nil {
			s.log("%s: handoff %s unreadable, skipped: %v", sessionID, item.rel, err)
			continue
		}
		// Skills refuses an empty handoff; it counts as sent and goes out once it has content.
		if entry.Content != "" {
			b.Handoffs = append(b.Handoffs, entry)
		}
		what.handoffs = append(what.handoffs, item)
	}
	changed, err = changedPlans(dir, cur.Plans, batchPlans)
	if err != nil {
		s.log("%s: plans not listed: %v", sessionID, err)
	}
	for _, item := range changed {
		entry, ok, err := planOf(dir, item)
		if errors.Is(err, errBinary) {
			// Skills cannot store it; it counts as sent and is looked at again only once it changes.
			s.reportOnce(sessionID, "binary:plans/"+item.rel, fmt.Sprintf("plan %s is %v, not sent", item.rel, err))
			what.plans = append(what.plans, item)
			continue
		}
		if err != nil {
			s.log("%s: plan %s unreadable, skipped: %v", sessionID, item.rel, err)
			continue
		}
		if !ok {
			// Skills would refuse the whole batch for it; it counts as sent and is never retried.
			s.reportOnce(sessionID, "plan:"+item.rel, fmt.Sprintf("plan %s is not one Skills accepts, not sent", item.rel))
		} else if strings.TrimSpace(entry.Content) != "" {
			b.Plans = append(b.Plans, entry)
		}
		what.plans = append(what.plans, item)
	}

	machineName := session["machineName"]
	if !truthy(machineName) {
		if name, err := s.hostname(); err == nil {
			machineName = name
		} else {
			s.log("%s: no machine name: %v", sessionID, err)
			machineName = nil
		}
	}
	b.Machine = machine{MachineName: machineName, ClaudeCodeVersion: session["claudeCodeVersion"], Account: session["account"]}
	b.Summary = map[string]any{}
	for _, key := range summaryKeys {
		if value, ok := summary[key]; ok {
			b.Summary[key] = value
		}
	}
	b.Summary["model"] = session["model"]
	b.Summary["gitAuthorEmail"] = session["gitAuthorEmail"]
	b.Summary["configRelease"] = s.readConfigRelease(dir, sessionID)
	if usage != nil {
		b.Usage = usage
		what.usageRaw = usageRaw
	}
	if err := fitBudget(b, what); err != nil {
		return nil, nil, "not encodable: " + err.Error()
	}
	return b, what, ""
}

// fitBudget shrinks a batch until its body fits bodyBudget: handoffs first, then half of the
// events, plans last, because while events are left over the next batch is certain to carry the
// plans too. What is dropped is not recorded as sent.
func fitBudget(b *batch, what *carried) error {
	for {
		body, err := encodeCompact(b)
		if err != nil {
			return err
		}
		if len(body) <= bodyBudget || (len(b.Handoffs) == 0 && len(b.Plans) == 0 && len(b.Events) <= 1) {
			return nil
		}
		switch {
		case len(b.Handoffs) > 0:
			dropped := b.Handoffs[len(b.Handoffs)-1].Path
			b.Handoffs = b.Handoffs[:len(b.Handoffs)-1]
			what.handoffs = without(what.handoffs, dropped)
		case len(b.Events) > 1:
			b.Events = b.Events[:len(b.Events)/2]
			b.seqs = b.seqs[:len(b.seqs)/2]
		default:
			dropped := b.Plans[len(b.Plans)-1]
			b.Plans = b.Plans[:len(b.Plans)-1]
			key := sessionPlanFile
			if dropped.Kind != "SESSION" && dropped.Path != nil {
				key = specPlanDir + *dropped.Path
			}
			what.plans = without(what.plans, key)
		}
	}
}

func without(items []snapshot, rel string) []snapshot {
	kept := items[:0]
	for _, item := range items {
		if item.rel != rel {
			kept = append(kept, item)
		}
	}
	return kept
}
