package delivery

import (
	"errors"
	"fmt"
	"io"

	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
)

// Summary is the one-line state of a checkout's release, as the commands and the session start
// hook print it.
func Summary(checkout *Checkout, out Outcome, state State) string {
	name := checkout.Name(state)
	switch out.State {
	case StateNone:
		if machine.Cloud() {
			// The tool guard refuses oba skills sync here, and a cloud session has no terminal of a
			// person to run it in; only the start of a new session fetches the config there.
			return fmt.Sprintf("No Skills config on this machine for %s: the session start could not fetch it from Skills. Start a new session.", name)
		}
		return fmt.Sprintf("No Skills config on this machine for %s. Run `oba skills sync` online once.", name)
	case StateUnverified:
		if machine.Cloud() {
			return fmt.Sprintf("The Skills config of %s does not verify, and the session start could not fetch it again from Skills; "+
				"tools are refused. Start a new session.", name)
		}
		return fmt.Sprintf("The Skills config of %s does not verify; tools are refused until `oba skills sync` restores it.", name)
	}
	line := fmt.Sprintf("%s: config release %d (%s)", name, out.Active, out.State)
	if out.ActiveCreatedAt != "" {
		line += " of " + out.ActiveCreatedAt
	}
	return line
}

// SignedOutLine says that the session runs on the cached release because the user is signed out of
// Kagi. Skills itself may be fine then, so the line does not call it unreachable.
func SignedOutLine(number int, createdAt string) string {
	return fmt.Sprintf("Skills was not asked for a newer config release: %v. Until then, this session runs on config release %d of %s.",
		machine.ErrKagiSignedOut, number, createdAt)
}

// Details are the lines that explain a state beyond the summary.
func Details(out Outcome) []string {
	var lines []string
	if out.Switched && out.Previous > 0 {
		lines = append(lines, fmt.Sprintf("Switched from release %d.", out.Previous))
	}
	if out.Staged > out.Active {
		switch {
		case out.AlwaysOnStaged:
			lines = append(lines, fmt.Sprintf("Config release %d changes always-on rules; restart Claude Code to use it.", out.Staged))
		case len(out.LiveSessions) > 0:
			lines = append(lines, fmt.Sprintf("Config release %d waits until the %d other sessions of this checkout end (or run `oba skills refresh`).", out.Staged, len(out.LiveSessions)))
		default:
			lines = append(lines, fmt.Sprintf("Config release %d is staged for the next session.", out.Staged))
		}
	}
	if errors.Is(out.Offline, machine.ErrKagiSignedOut) && out.Active > 0 {
		lines = append(lines, SignedOutLine(out.Active, out.ActiveCreatedAt))
	} else if out.Offline != nil && out.Active > 0 {
		lines = append(lines, fmt.Sprintf("Skills is unreachable or its newest release was not taken (%v); this session runs on config release %d of %s.", out.Offline, out.Active, out.ActiveCreatedAt))
	} else if out.Offline != nil {
		lines = append(lines, fmt.Sprintf("Skills was not reached: %v", out.Offline))
	}
	for _, problem := range out.Restored {
		lines = append(lines, "Restored "+problem.String())
	}
	for _, problem := range out.Problems {
		lines = append(lines, "Not restored: "+problem.String())
	}
	for _, warning := range out.Warnings {
		lines = append(lines, "Warning: "+warning)
	}
	return lines
}

// Recognition says how the checkout was recognised: its kind and the remote on the repository
// list that names it. A NotSkills checkout's own remotes are never named, as they are not Skills'.
func Recognition(checkout *Checkout) string {
	switch checkout.Kind {
	case Delivered:
		return fmt.Sprintf("%s: recognised by remote %s (%s).", checkout.Kind, checkout.RemoteName, checkout.Remote)
	case NotCutOver:
		return fmt.Sprintf("%s: recognised by remote %s (%s), but .agents/.managed.json syncs its agent config from elsewhere; Skills leaves it alone.",
			checkout.Kind, checkout.RemoteName, checkout.Remote)
	case NotSkills:
		return fmt.Sprintf("%s: no remote of %s is on the organization's repository list; Skills delivers nothing here and records nothing of it.",
			checkout.Kind, checkout.Root)
	}
	return fmt.Sprintf("%s: %s is in no git checkout.", checkout.Kind, checkout.Root)
}

// UnresolvedWarnings name the ssh hosts that could not be resolved while the checkout's remotes
// were matched; such a remote may name a listed repository that was not recognised.
func UnresolvedWarnings(checkout *Checkout) []string {
	warnings := make([]string, 0, len(checkout.Unresolved))
	for _, host := range checkout.Unresolved {
		warnings = append(warnings, "ssh could not resolve the host "+host+"; a remote over it may not be recognised")
	}
	return warnings
}

// NewRecognitionView is the --json result of oba skills status for a checkout Skills does not deliver.
func NewRecognitionView(checkout *Checkout) OutcomeView {
	return OutcomeView{
		Checkout: checkout.Root, Kind: checkout.Kind.String(), Repository: checkout.Remote, Remote: checkout.Remote,
		RemoteName: checkout.RemoteName, LiveSessions: []Session{}, Problems: []string{}, Warnings: UnresolvedWarnings(checkout),
	}
}

// PrintOutcome prints the summary and the details, each line after prefix.
func PrintOutcome(w io.Writer, prefix string, checkout *Checkout, out Outcome, state State) {
	_, _ = fmt.Fprintln(w, prefix+Summary(checkout, out, state))
	for _, line := range Details(out) {
		_, _ = fmt.Fprintln(w, prefix+line)
	}
}

// SessionName names a live session: its Claude Code session id, else the launcher that started it.
func SessionName(s Session) string {
	if s.SessionID != "" {
		return s.SessionID
	}
	return "started by oba skills launch"
}

// OutcomeView is the --json result of oba skills sync, refresh and status.
type OutcomeView struct {
	Checkout   string `json:"checkout"`
	Kind       string `json:"kind"`
	Repository string `json:"repository"`
	// Remote is the listed remote that names the repository, and RemoteName the git remote it
	// came from.
	Remote         string    `json:"remote,omitempty"`
	RemoteName     string    `json:"remoteName,omitempty"`
	State          string    `json:"state,omitempty"`
	Active         int       `json:"active,omitempty"`
	CreatedAt      string    `json:"createdAt,omitempty"`
	ManifestSHA256 string    `json:"manifestSha256,omitempty"`
	Latest         int       `json:"latest,omitempty"`
	Staged         int       `json:"staged,omitempty"`
	CheckedAt      string    `json:"checkedAt,omitempty"`
	Switched       bool      `json:"switched,omitempty"`
	Offline        string    `json:"offline,omitempty"`
	LiveSessions   []Session `json:"liveSessions"`
	Problems       []string  `json:"problems"`
	Warnings       []string  `json:"warnings"`
}

// NewOutcomeView is the --json result of an outcome; its lists are empty, never null.
func NewOutcomeView(checkout *Checkout, out Outcome, state State) OutcomeView {
	view := OutcomeView{
		Checkout: checkout.Root, Kind: checkout.Kind.String(), Repository: checkout.Name(state), Remote: checkout.Remote,
		RemoteName: checkout.RemoteName, State: out.State, Active: out.Active,
		CreatedAt: out.ActiveCreatedAt, ManifestSHA256: out.ManifestSHA256, Latest: out.Latest, Staged: out.Staged,
		CheckedAt: state.CheckedAt, Switched: out.Switched, LiveSessions: out.LiveSessions,
		Problems: []string{}, Warnings: out.Warnings,
	}
	if view.LiveSessions == nil {
		view.LiveSessions = []Session{}
	}
	if view.Warnings == nil {
		view.Warnings = []string{}
	}
	if out.Offline != nil {
		view.Offline = out.Offline.Error()
	}
	for _, problem := range out.Problems {
		view.Problems = append(view.Problems, problem.String())
	}
	return view
}
