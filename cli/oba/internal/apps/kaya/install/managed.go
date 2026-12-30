package install

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"os"
	"path/filepath"
	"regexp"
	"slices"
	"time"

	"github.com/korurlabs/oba-cli/internal/dojo/jsonedit"
)

// DropInName is the file name of Kaya's drop-in among the managed settings of Claude Code, which
// merges managed-settings.json first and then every *.json of managed-settings.d in alphabetical
// order.
const DropInName = "50-skills.json"

// KayaDropInName is the drop-in an install under the former kaya name put in the same folder. Its
// hooks call oba kaya, so beside the current drop-in every hook would run twice; only root can
// remove it.
const KayaDropInName = "50-kaya.json"

// InForceName is the file name of the in-force proof in Kaya's folder of the user config directory.
const InForceName = "in-force.json"

// recordCommand is the subcommand of oba skills hook that captures a session for Kaya.
const recordCommand = "record"

// recordTimeout bounds the record hook in seconds: it only queues the event on disk.
const recordTimeout = 5

// SessionStartTimeout is the session start hook's timeout in seconds. On a fresh machine the hook
// fetches the repository list and its first release, which the session cannot work without, for
// up to 60 s each; it ends all of it within a budget it derives from this timeout, so Claude Code
// never cancels it and discards its answer. Elsewhere it syncs for 3 s online at most.
const SessionStartTimeout = 90

// PlanGateTimeout is the timeout in seconds of the plan gate on ExitPlanMode, which holds the call
// while it waits for the review in Kaya. The gate answers a minute before it, because Claude Code
// lets a call whose hook it cancelled go on to the plan dialog without the link.
const PlanGateTimeout = 960

// hookEvents are the Claude Code events Kaya's delivery hooks into, with the subcommand, its
// timeout in seconds and the spinner text while it runs: session start may sync with Kaya (see
// SessionStartTimeout) and fetch plan feedback (2 s at most), the plan gate waits for a plan's
// review (see PlanGateTimeout) and records an approval given in the terminal, the others read
// local state. PostToolUse and UserPromptSubmit hand the session the plan feedback oba kaya watch
// fetched. A LaptopOnly entry is left out of the cloud renderings: nobody waits at a cloud run.
var hookEvents = []struct {
	Event, Command string
	Matcher        string
	Timeout        int
	StatusMessage  string
	LaptopOnly     bool
}{
	{Event: "SessionStart", Command: "session-start", Timeout: SessionStartTimeout},
	{Event: "SessionEnd", Command: "session-end", Timeout: 5},
	{Event: "PreToolUse", Command: "pre-tool-use", Matcher: "*", Timeout: 60},
	{Event: "PreToolUse", Command: "plan-gate", Matcher: "ExitPlanMode", Timeout: PlanGateTimeout,
		StatusMessage: "Waiting for the plan review in Kaya", LaptopOnly: true},
	{Event: "UserPromptSubmit", Command: "user-prompt-submit", Timeout: 5},
	{Event: "PostToolUse", Command: "post-tool-use", Matcher: "*", Timeout: 5},
	{Event: "PostToolUse", Command: "plan-gate", Matcher: "ExitPlanMode", Timeout: 30, LaptopOnly: true},
}

// recordEvents are the Claude Code events the record hook captures for Kaya, with the tools whose
// calls it captures; an empty matcher captures every occurrence of the event.
var recordEvents = []struct{ Event, Matcher string }{
	{Event: "PreToolUse", Matcher: "Agent|Skill|ExitPlanMode"},
	{Event: "UserPromptSubmit"},
	{Event: "UserPromptExpansion"},
	{Event: "SessionStart"},
	{Event: "PostToolUse", Matcher: "Agent|Skill|Bash|Edit|Write|MultiEdit|ExitPlanMode"},
	{Event: "PostToolUseFailure", Matcher: "Agent|Skill|Bash|Edit|Write|MultiEdit"},
	{Event: "SubagentStart"},
	{Event: "SubagentStop"},
	{Event: "Stop"},
	{Event: "SessionEnd"},
	{Event: "PermissionDenied"},
}

// CloudObaPath is where the setup script of a Claude Code cloud environment installs oba. The
// cloud hook entries name this fixed path, so an oba upgrade leaves the settings unchanged.
const CloudObaPath = "/usr/local/bin/oba"

// CloudMarkerPath is the file the setup script of a cloud environment writes last, after oba and
// the git hooks are in place. A cloud hook entry runs oba only where it exists, so the same
// entries do nothing on a laptop, where the drop-in registers Kaya's hooks.
const CloudMarkerPath = "/etc/oba-skills/cloud"

// cloudRecordTimeouts are the record hook timeouts in seconds of a cloud environment at Stop and
// SessionEnd. At these events the record hook of a cloud run reads the branch with git, queues the
// event and then waits while the session's queue is sent to Kaya, for at most 20 seconds at Stop
// and 1 second at SessionEnd, because the environment can be reclaimed with the last events
// unsent. Stop gets 25 seconds instead of recordTimeout, so the hook can wait out its 20 seconds
// before Claude Code ends it. SessionEnd has the 5 seconds of recordTimeout,
// named here so that they stay when recordTimeout changes: Claude Code gives the SessionEnd hooks
// together 1.5 seconds unless one of them sets a longer timeout, so this value is the most the end
// of a session waits for the record hook.
var cloudRecordTimeouts = map[string]int{"Stop": 25, "SessionEnd": 5}

// cloudStopEvents are the events at which exit status 2 of a hook keeps Claude or a subagent from
// stopping and continues the conversation. A cloud session runs unattended, so blocking its end
// would keep it running and spending although no retry brings a missing oba back. SessionEnd is
// not one of them: status 2 there blocks nothing and only shows stderr.
var cloudStopEvents = map[string]bool{"Stop": true, "SubagentStop": true}

// cloudBlockOnFailureEvents are the events at which a cloud hook entry that fails blocks the
// action, as exit status 2 does there: the tool call, the prompt, or the expansion of a typed
// command. Claude Code otherwise treats a hook that crashes, times out or cannot start as a
// non-blocking error, and an unattended cloud session would act without Kaya's hooks and go
// unrecorded. The other events of the entries cannot be blocked, except Stop and SubagentStop,
// where blocking would keep the session running and Claude Code ignores onFailure. Only the cloud
// policy sets it, because only a cloud environment's setup script installs that drop-in. The
// server-managed settings reach every member's laptop too, where an entry is meant to do nothing:
// a laptop whose shell cannot run it, as PowerShell runs it on Windows without Git Bash, would
// then have every prompt blocked.
var cloudBlockOnFailureEvents = map[string]bool{"PreToolUse": true, "UserPromptSubmit": true, "UserPromptExpansion": true}

// cloudDenyRules refuse a cloud session the commands that review or merge a pull request, change
// a ruleset or a branch protection, start, rerun, cancel, enable or disable a GitHub Actions
// workflow, send a repository dispatch event, change a webhook, create a repository, call the
// GraphQL API, write a ref, a tag, a file, a release or a merge through the REST API, or force a
// push, and every edit of agent configuration. GitHub lets the session do all of that as the
// routine's owner. The REST writes would move a branch or create a tag past the push check, which
// sees only git push. One rule refuses both dispatch endpoints, of a workflow and
// of the repository, because a repository dispatch event starts every workflow that listens for
// it. The gh api rules on repository creation also refuse a fork and a copy of a template
// repository. GraphQL is refused as a whole because one mutation reaches each of the refused REST
// actions. A * matches any text, spaces and slashes included, so a gh api rule holds wherever the
// flags stand. The Bash rules match command text only, so they add depth to the limits outside
// the session and are no seal on their own.
// Of the Claude Code Remote server that the control plane attaches to a cloud session, only the
// repository tools add_repo and register_repo_root are refused here, because another repository
// attached to the session comes with push access on the routine owner's account, so the session
// could push outside its pull request, past the push check and outside what Kaya watches. The
// server as a whole cannot be refused: the session follows its pull request with the server's
// subscribe_pr_activity and unsubscribe_pr_activity, and no allow rule exempts a tool from a deny.
// The read-only check_repo_access and list_repos stay, and the pre-tool-use hook refuses the
// server's other tools, whose names are not documented. RemoteTrigger is refused because it
// creates, updates and runs cloud scheduled tasks, so it could rewrite the routine that starts the
// session.
// The Edit rules refuse the file tools, a Write included, on every turn of the session; a script
// started from Bash can still write such a file, so a person's approval on GitHub stays the gate.
// The last rules keep the session away from what switches Kaya off: the managed settings, the
// marker and the oba the hooks run.
var cloudDenyRules = slices.Concat([]string{
	"Bash(gh api *pulls/*/reviews*)",
	"Bash(gh api *pulls/*/merge*)",
	"Bash(gh api *rulesets*)",
	"Bash(gh api *branches/*/protection*)",
	"Bash(gh api */dispatches*)",
	"Bash(gh api *actions/workflows/*/disable*)",
	"Bash(gh api *actions/workflows/*/enable*)",
	"Bash(gh api *actions/runs/*/rerun*)",
	"Bash(gh api *actions/runs/*cancel*)",
	"Bash(gh api *actions/jobs/*/rerun*)",
	"Bash(gh api */hooks*)",
	"Bash(gh api *orgs/*/repos*)",
	"Bash(gh api *user/repos*)",
	"Bash(gh api */generate*)",
	"Bash(gh api */forks*)",
	"Bash(gh api *graphql*)",
	// A ref or tag write moves any branch, a forced one included, or creates a tag that starts a
	// release workflow; a contents write commits a file; merges and update-branch merge one branch
	// into another; a release publishes one.
	"Bash(gh api *git/refs*)",
	"Bash(gh api *git/tags*)",
	"Bash(gh api *releases*)",
	"Bash(gh api *contents/*)",
	"Bash(gh api *merges*)",
	"Bash(gh api *update-branch*)",
	"Bash(gh release *)",
	"Bash(gh pr review*)",
	"Bash(gh pr merge*)",
	"Bash(gh workflow *)",
	"Bash(gh run rerun*)",
	"Bash(gh run cancel*)",
	"Bash(gh repo create*)",
	// A branch rename needs only push access to that branch and moves the branch past the push
	// check. A gh alias can name any refused gh command under a new word, and a call to the GitHub
	// API host, by curl or another tool, can make any of the refused REST writes. The host rule
	// matches where api.github.com is a word of its own, after a space.
	"Bash(gh api *branches/*/rename*)",
	"Bash(gh alias *)",
	"Bash(* api.github.com*)",
	"Bash(git push --force*)",
	"Bash(git push -f*)",
	"Bash(git push * +*)",
	// The force flags also after the remote or the refspec; --force* covers --force-with-lease.
	"Bash(git push * --force*)",
	"Bash(git push * -f *)",
	"Bash(git push * -f)",
	// A session must not start another cloud session outside Kaya, which would run without Kaya's
	// watch and possibly in an environment without this policy; --remote is the older name of
	// --cloud. Like the other Bash rules these match command text only, so they add depth and are
	// no seal.
	"Bash(*claude *--cloud*)",
	"Bash(*claude *--remote*)",
	// Attaching another repository gives the session push access outside its pull request, past
	// the push check and outside what Kaya watches. Each tool has a rule under every name of the
	// server, because a rule matches the server name exactly.
}, remoteToolRules("add_repo", "register_repo_root"), []string{
	// The built-in tool that creates, updates and runs cloud scheduled tasks could rewrite the
	// routine that starts the session.
	"RemoteTrigger",
	// Agent configuration, the paths AgentConfigPathMatcher lists in the Kazan approval view: an agent
	// never edits what steers the next agent, so these changes come from a person.
	"Edit(.github/**)",
	"Edit(**/.agents/**)",
	"Edit(**/.claude/**)",
	"Edit(**/.kaya/**)",
	"Edit(**/.codex/**)",
	"Edit(**/AGENTS.md)",
	"Edit(**/CLAUDE.md)",
	"Edit(**/CLAUDE.local.md)",
	"Edit(**/.mcp.json)",
	// The managed settings, the cloud marker and the oba of the hooks: a session that deletes or
	// replaces one of them turns off the deny rules or Kaya's hooks, and the settings reload while it
	// runs. A // path is absolute. The Bash rules catch the commands that name these paths after a
	// word, such as rm, mv, cp, chmod and a cd into the folder.
	"Edit(//etc/claude-code/**)",
	"Edit(//etc/oba-skills/**)",
	"Edit(//usr/local/bin/oba)",
	"Bash(* /etc/claude-code*)",
	"Bash(* /etc/oba-skills*)",
	"Bash(* /usr/local/bin/oba*)",
})

// RemoteServerNames are the names under which the control plane registers its Claude Code Remote
// MCP server in a cloud session, one for each way a session is created. Claude Code matches the
// server name in a rule exactly, case included, so a rule holds for the server only under all
// three. The pre-tool-use hook of oba skills hook reads the same names.
var RemoteServerNames = []string{"Claude_Code_Remote", "claude-code-remote", "bf7c680d-5fdc-5ef4-b4a0-abadb619bf0a"}

// remoteToolRules are the permission rules on each of tools of the Claude Code Remote server, one
// for each name the server is registered under.
func remoteToolRules(tools ...string) []string {
	var rules []string
	for _, tool := range tools {
		for _, server := range RemoteServerNames {
			rules = append(rules, "mcp__"+server+"__"+tool)
		}
	}
	return rules
}

var sha256Hex = regexp.MustCompile(`^[0-9a-f]{64}$`)

// RefuseRoot fails for the effective user id 0. Every file install writes belongs to the
// developer, and the drop-in only needs root for one copy by a system binary, so install never
// writes as root and a binary the developer can replace never gains root. Only the print forms of
// install, which write nothing, run as root, for the setup script of a cloud environment.
func RefuseRoot(euid int) error {
	if euid != 0 {
		return nil
	}
	return errors.New("oba kaya install does not run as root: run oba kaya install as your own user, without sudo; " +
		"oba kaya install --managed prints the one sudo line the managed drop-in needs")
}

// ManagedDir is the folder of the managed settings drop-ins of Claude Code on goos. Only root can
// write it.
func ManagedDir(goos string) (string, error) {
	switch goos {
	case "darwin":
		return "/Library/Application Support/ClaudeCode/managed-settings.d", nil
	case "linux":
		return "/etc/claude-code/managed-settings.d", nil
	}
	return "", fmt.Errorf("the managed settings of Claude Code are supported on macOS and Linux, not on %s", goos)
}

// rootGroup is the group with id 0 on goos, which owns the installed drop-in beside root.
func rootGroup(goos string) (string, error) {
	switch goos {
	case "darwin":
		return "wheel", nil
	case "linux":
		return "root", nil
	}
	return "", fmt.Errorf("the managed settings of Claude Code are supported on macOS and Linux, not on %s", goos)
}

// DropInPath is Kaya's drop-in in the managed settings folder managedDir.
func DropInPath(managedDir string) string {
	return filepath.Join(managedDir, DropInName)
}

// DefaultInForcePath is the in-force proof in the user config directory,
// <user config dir>/oba/kaya/in-force.json.
func DefaultInForcePath() (string, error) {
	base, err := os.UserConfigDir()
	if err != nil {
		return "", fmt.Errorf("find the user config directory: %w", err)
	}
	return filepath.Join(base, "oba", "kaya", InForceName), nil
}

type statusLine struct {
	Type    string `json:"type"`
	Command string `json:"command"`
}

// RenderManaged renders the drop-in that registers Kaya's delivery hooks, its record hook and its
// status line with the oba at obaPath, under the keys hooks and statusLine only. The same path
// always gives the same bytes, so an installed drop-in can be compared with the rendering of the
// running oba.
func RenderManaged(obaPath string) ([]byte, error) {
	if !filepath.IsAbs(obaPath) {
		return nil, fmt.Errorf("the oba path %q is not absolute", obaPath)
	}
	oba := shellQuote(obaPath)
	hooks, err := renderHooks(true,
		func(_, subcommand string) string { return oba + " skills hook " + subcommand },
		func(string) int { return recordTimeout },
		func(string) string { return "" },
	)
	if err != nil {
		return nil, err
	}
	dropIn := jsonedit.NewObject()
	if err := dropIn.Set("hooks", hooks); err != nil {
		return nil, err
	}
	if err := dropIn.Set("statusLine", statusLine{Type: "command", Command: oba + " skills statusline"}); err != nil {
		return nil, err
	}
	return dropIn.Marshal()
}

// renderHooks renders the hooks object of Kaya's delivery hooks and its record hook, in the order
// of hookEvents and recordEvents, the LaptopOnly ones only for a laptop. Each entry of an event runs command(event, subcommand) and sets
// onFailureOf(event) as its onFailure, which an empty value leaves out, and the record entry of an
// event waits recordTimeoutOf(event) seconds.
func renderHooks(laptop bool, command func(event, subcommand string) string, recordTimeoutOf func(event string) int,
	onFailureOf func(event string) string) (*jsonedit.Object, error) {
	var events []string
	groups := map[string][]hookGroup{}
	add := func(event, matcher, subcommand string, timeout int, statusMessage string) {
		if _, ok := groups[event]; !ok {
			events = append(events, event)
		}
		groups[event] = append(groups[event], hookGroup{
			Matcher: matcher,
			Hooks: []hookHandler{{
				Type: "command", Command: command(event, subcommand), Timeout: timeout, StatusMessage: statusMessage,
				OnFailure: onFailureOf(event),
			}},
		})
	}
	for _, event := range hookEvents {
		if event.LaptopOnly && !laptop {
			continue
		}
		add(event.Event, event.Matcher, event.Command, event.Timeout, event.StatusMessage)
	}
	for _, event := range recordEvents {
		add(event.Event, event.Matcher, recordCommand, recordTimeoutOf(event.Event), "")
	}
	hooks := jsonedit.NewObject()
	for _, event := range events {
		if err := hooks.Set(event, groups[event]); err != nil {
			return nil, err
		}
	}
	return hooks, nil
}

// cloudHookCommand is the command of a cloud hook entry of event for oba skills hook subcommand.
// Without the marker it exits 0 and runs nothing, unless requireMarker is set: then it names the
// missing marker on stderr and exits as it does for a missing oba. With the marker but without an
// executable oba it names the missing oba on stderr and exits 2, which blocks the tool call or the
// prompt, because a session in an environment marked as set up must not go on without Kaya's
// hooks. At the events of cloudStopEvents it exits 1 instead, a non-blocking error, so the session
// still ends. Otherwise it replaces the shell with oba, which reads the hook's input and gives
// Claude Code its exit status.
func cloudHookCommand(markerPath, obaPath, event, subcommand string, requireMarker bool) string {
	marker, oba := shellQuote(markerPath), shellQuote(obaPath)
	missingStatus := "2"
	if cloudStopEvents[event] {
		// Blocking a stop would keep an unattended session running, and nothing it does brings the
		// missing file back, so a stop only reports it.
		missingStatus = "1"
	}
	// The server-managed entries also reach every laptop, where no marker exists and an entry must
	// do nothing.
	markerTest := "[ -e " + marker + " ] || exit 0; "
	if requireMarker {
		// Only the setup script of a cloud environment installs the cloud policy, and it writes the
		// marker last, so where the policy holds and the marker is gone a session removed it to
		// switch Kaya's hooks off. The entry then refuses as it does for a missing oba.
		markerTest = "[ -e " + marker + " ] || { printf 'oba skills: %s is missing; " +
			"the setup script of this environment did not write it\\n' " + marker + " >&2; exit " + missingStatus + "; }; "
	}
	return markerTest + "[ -x " + oba + " ] || { printf 'oba skills: %s is missing; " +
		"the setup script of this environment did not install it\\n' " + oba + " >&2; exit " + missingStatus +
		"; }; exec " + oba + " skills hook " + subcommand
}

// renderCloudHooks renders Kaya's hook entries for a cloud environment: every entry wrapped by
// cloudHookCommand around the oba of the setup script, with the cloud record timeouts. For the
// cloud policy, cloudPolicy is set: every entry then requires the marker, and the events of
// cloudBlockOnFailureEvents get onFailure block.
func renderCloudHooks(cloudPolicy bool) (*jsonedit.Object, error) {
	return renderHooks(false,
		func(event, subcommand string) string {
			return cloudHookCommand(CloudMarkerPath, CloudObaPath, event, subcommand, cloudPolicy)
		},
		func(event string) int {
			if timeout, ok := cloudRecordTimeouts[event]; ok {
				return timeout
			}
			return recordTimeout
		},
		func(event string) string {
			if cloudPolicy && cloudBlockOnFailureEvents[event] {
				return "block"
			}
			return ""
		},
	)
}

// attribution is the attribution setting of Claude Code. A cloud session does not read the
// person's user settings, so a managed source has to hide the commit trailer, the pull request
// line and the session link that Claude Code adds by default.
type attribution struct {
	Commit     string `json:"commit"`
	PR         string `json:"pr"`
	SessionURL bool   `json:"sessionUrl"`
}

// noAttribution hides every attribution. Empty strings and false, rather than attribution false,
// are read by every Claude Code version that knows the setting.
var noAttribution = attribution{Commit: "", PR: "", SessionURL: false}

// RenderServerManaged renders the server-managed settings an Owner pastes into the Claude Code
// admin settings when a cloud environment does not load the cloud policy drop-in: merge, so that
// a laptop keeps applying its own drop-in beside them, no attribution, and the cloud hook
// entries, which do nothing on a laptop and set no onFailure. It holds no statusLine and no
// claudeMd, which would replace a laptop's own under merge. It needs no input, so every oba
// renders the same bytes.
func RenderServerManaged() ([]byte, error) {
	hooks, err := renderCloudHooks(false)
	if err != nil {
		return nil, err
	}
	settings := jsonedit.NewObject()
	if err := settings.Set("managedSourcesBehavior", "merge"); err != nil {
		return nil, err
	}
	if err := settings.Set("attribution", noAttribution); err != nil {
		return nil, err
	}
	if err := settings.Set("hooks", hooks); err != nil {
		return nil, err
	}
	return settings.Marshal()
}

// cloudPermissions is the permissions setting of the cloud policy. DenyInsteadOfPrompting denies a
// tool call that would wait on a permission prompt, and leaves out the question and plan tools: a
// cloud session runs unattended, so a prompt would leave it waiting where nobody sees it.
type cloudPermissions struct {
	DisableBypassPermissionsMode string   `json:"disableBypassPermissionsMode"`
	DenyInsteadOfPrompting       bool     `json:"denyInsteadOfPrompting"`
	Deny                         []string `json:"deny"`
}

// RenderCloudPolicy renders the managed settings drop-in that the setup script of a cloud
// environment installs: no bypass of permissions, a denial instead of every permission prompt, the
// deny rules, managed permission rules and
// managed hooks only, so that a hook or a rule planted in a branch's project settings never runs
// in a cloud session, then no attribution and the cloud hook entries, which block the action when
// they fail. It needs no input, so every oba renders the same bytes.
func RenderCloudPolicy() ([]byte, error) {
	hooks, err := renderCloudHooks(true)
	if err != nil {
		return nil, err
	}
	policy := jsonedit.NewObject()
	permissions := cloudPermissions{DisableBypassPermissionsMode: "disable", DenyInsteadOfPrompting: true, Deny: cloudDenyRules}
	if err := policy.Set("permissions", permissions); err != nil {
		return nil, err
	}
	if err := policy.Set("allowManagedPermissionRulesOnly", true); err != nil {
		return nil, err
	}
	if err := policy.Set("allowManagedHooksOnly", true); err != nil {
		return nil, err
	}
	if err := policy.Set("attribution", noAttribution); err != nil {
		return nil, err
	}
	if err := policy.Set("hooks", hooks); err != nil {
		return nil, err
	}
	return policy.Marshal()
}

// ManagedPlan is the drop-in install --managed renders and where it belongs.
type ManagedPlan struct {
	// Dir is the managed settings folder and Path the drop-in in it.
	Dir, Path string
	// Content is the rendered drop-in.
	Content []byte
	// Group owns the installed drop-in beside root: wheel on macOS, root on Linux.
	Group string
}

// BuildManaged renders the drop-in for the oba of opts and says where it belongs, writing nothing.
func BuildManaged(opts Options) (ManagedPlan, error) {
	if opts.ManagedDir == "" {
		return ManagedPlan{}, errors.New("the managed settings folder of Claude Code is not set")
	}
	group, err := rootGroup(opts.GOOS)
	if err != nil {
		return ManagedPlan{}, err
	}
	content, err := RenderManaged(opts.ObaPath)
	if err != nil {
		return ManagedPlan{}, err
	}
	return ManagedPlan{Dir: opts.ManagedDir, Path: DropInPath(opts.ManagedDir), Content: content, Group: group}, nil
}

// Stage writes the rendered drop-in to a new file in tempDir, readable by its owner only, and
// returns its path. It never opens the managed settings folder.
func (p ManagedPlan) Stage(tempDir string) (string, error) {
	file, err := os.CreateTemp(tempDir, "oba-skills-drop-in-*.json")
	if err != nil {
		return "", fmt.Errorf("write the drop-in into %s: %w", tempDir, err)
	}
	name := file.Name()
	_, writeErr := file.Write(p.Content)
	if err := errors.Join(writeErr, file.Close()); err != nil {
		_ = os.Remove(name)
		return "", fmt.Errorf("write %s: %w", name, err)
	}
	return name, nil
}

// InstallStep is the one root step that installs the staged file as the drop-in. It runs only the
// system binaries /bin/mkdir and /usr/bin/install, which copies the file owned by root with mode
// 0644, so no code the developer can replace runs as root.
func (p ManagedPlan) InstallStep(staged string) string {
	return fmt.Sprintf("sudo /bin/mkdir -p %s && sudo /usr/bin/install -m 0644 -o root -g %s %s %s",
		shellQuote(p.Dir), p.Group, shellQuote(staged), shellQuote(p.Path))
}

// RemoveKayaDropInStep is the root step that removes the drop-in of the former kaya name from
// managedDir; it runs only the system binary /bin/rm.
func RemoveKayaDropInStep(managedDir string) string {
	return "sudo /bin/rm -f " + shellQuote(filepath.Join(managedDir, KayaDropInName))
}

// RemoveManagedStep is the root step that removes Kaya's drop-in from managedDir; it runs only
// the system binary /bin/rm.
func RemoveManagedStep(managedDir string) string {
	return "sudo /bin/rm -f " + shellQuote(DropInPath(managedDir))
}

// InForceProof proves that Claude Code applies the installed drop-in: oba kaya doctor --probe
// writes it when a session it started queued an event through the record hook, which only the
// drop-in registers. A higher managed source makes Claude Code skip the drop-in without a
// warning, so its mere presence proves nothing. The proof names the drop-in by the sha256 of its
// content, in lower-case hex, so a changed drop-in needs a new proof.
type InForceProof struct {
	DropInSha256 string    `json:"dropInSha256"`
	ProvedAt     time.Time `json:"provedAt"`
}

// DropInSha256 is the sha256 of a drop-in's content in lower-case hex, as the in-force proof
// names it.
func DropInSha256(content []byte) string {
	sum := sha256.Sum256(content)
	return hex.EncodeToString(sum[:])
}

// SaveInForce writes the in-force proof to path by rename, readable by its owner only, creating
// its folder. provedAt is stored in UTC.
func SaveInForce(path string, proof InForceProof) error {
	if !sha256Hex.MatchString(proof.DropInSha256) {
		return fmt.Errorf("dropInSha256 %q is not a lower-case hex sha256", proof.DropInSha256)
	}
	if proof.ProvedAt.IsZero() {
		return errors.New("provedAt is missing")
	}
	proof.ProvedAt = proof.ProvedAt.UTC()
	data, err := json.MarshalIndent(proof, "", "  ")
	if err != nil {
		return fmt.Errorf("encode the in-force proof: %w", err)
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		return fmt.Errorf("create %s: %w", filepath.Dir(path), err)
	}
	return writeAtomic(path, append(data, '\n'), 0o600)
}

// RemoveInForce deletes the in-force proof at path; a missing proof is not an error.
func RemoveInForce(path string) error {
	if err := os.Remove(path); err != nil && !errors.Is(err, fs.ErrNotExist) {
		return fmt.Errorf("remove %s: %w", path, err)
	}
	return nil
}

// LoadInForce reads the in-force proof at path. A missing file is no proof, and not an error.
func LoadInForce(path string) (InForceProof, bool, error) {
	data, err := readOptional(path)
	if err != nil || data == nil {
		return InForceProof{}, false, err
	}
	var proof InForceProof
	if err := json.Unmarshal(data, &proof); err != nil {
		return InForceProof{}, false, fmt.Errorf("%s: %w", path, err)
	}
	if !sha256Hex.MatchString(proof.DropInSha256) {
		return InForceProof{}, false, fmt.Errorf("%s: dropInSha256 %q is not a lower-case hex sha256", path, proof.DropInSha256)
	}
	if proof.ProvedAt.IsZero() {
		return InForceProof{}, false, fmt.Errorf("%s: provedAt is missing", path)
	}
	return proof, true, nil
}

// dropInState says whether Kaya's drop-in is installed and proved in force; reason says why it
// is not in force, for the user.
type dropInState struct {
	installed bool
	inForce   bool
	reason    string
}

// checkDropIn compares the in-force proof with the installed drop-in. Every failure to read
// either leaves the drop-in unproved and names the failure, so the user hooks are never removed
// on a guess.
func checkDropIn(opts Options) dropInState {
	path := DropInPath(opts.ManagedDir)
	installed, err := readOptional(path)
	if err != nil {
		return dropInState{installed: true, reason: "the drop-in is unreadable: " + err.Error()}
	}
	if installed == nil {
		return dropInState{reason: "no drop-in at " + path}
	}
	proof, ok, err := LoadInForce(opts.InForcePath)
	switch {
	case err != nil:
		return dropInState{installed: true, reason: "the in-force proof is not valid: " + err.Error()}
	case !ok:
		return dropInState{installed: true, reason: "no in-force proof at " + opts.InForcePath + " yet"}
	}
	if proof.DropInSha256 != DropInSha256(installed) {
		return dropInState{installed: true, reason: "the in-force proof names another drop-in than the one installed"}
	}
	return dropInState{installed: true, inForce: true}
}
