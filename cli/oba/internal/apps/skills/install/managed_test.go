package install

import (
	"bytes"
	"encoding/json"
	"errors"
	"os"
	"os/exec"
	"path/filepath"
	"slices"
	"strconv"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/jsonedit"
)

type dropIn struct {
	Hooks      map[string][]hookGroup `json:"hooks"`
	StatusLine statusLine             `json:"statusLine"`
}

func renderDropIn(t *testing.T, obaPath string) (dropIn, []byte) {
	t.Helper()
	content, err := RenderManaged(obaPath)
	if err != nil {
		t.Fatal(err)
	}
	var parsed dropIn
	if err := json.Unmarshal(content, &parsed); err != nil {
		t.Fatalf("the drop-in is not JSON: %v\n%s", err, content)
	}
	return parsed, content
}

func TestRenderManaged_holdsOnlyTheHooksAndTheStatusLine(t *testing.T) {
	_, content := renderDropIn(t, "/opt/homebrew/bin/oba")
	object, err := jsonedit.Parse(content)
	if err != nil {
		t.Fatal(err)
	}
	_, hasHooks := object.Get("hooks")
	_, hasStatusLine := object.Get("statusLine")
	if object.Len() != 2 || !hasHooks || !hasStatusLine {
		t.Fatalf("drop-in keys are not hooks and statusLine only: %s", content)
	}
}

// TestRenderManaged_registersEverySkillsHookWithItsMatcherAndTimeout checks that the managed drop-in
// registers every Skills hook under its event with the expected matcher, command, timeout and status
// message, among them the plan gate before and after ExitPlanMode and the recorder for
// PermissionDenied.
func TestRenderManaged_registersEverySkillsHookWithItsMatcherAndTimeout(t *testing.T) {
	const oba = "/opt/homebrew/bin/oba"
	parsed, _ := renderDropIn(t, oba)
	tests := []struct {
		event, matcher, command string
		timeout                 int
		statusMessage           string
	}{
		{event: "SessionStart", command: "session-start", timeout: 90},
		{event: "SessionEnd", command: "session-end", timeout: 5},
		{event: "PreToolUse", matcher: "*", command: "pre-tool-use", timeout: 60},
		{event: "PreToolUse", matcher: "ExitPlanMode", command: "plan-gate", timeout: PlanGateTimeout,
			statusMessage: "Waiting for the plan review in Skills"},
		{event: "UserPromptSubmit", command: "user-prompt-submit", timeout: 5},
		{event: "PostToolUse", matcher: "*", command: "post-tool-use", timeout: 5},
		{event: "PostToolUse", matcher: "ExitPlanMode", command: "plan-gate", timeout: 30},
		{event: "PreToolUse", matcher: "Agent|Skill|ExitPlanMode", command: "record", timeout: 5},
		{event: "UserPromptSubmit", command: "record", timeout: 5},
		{event: "UserPromptExpansion", command: "record", timeout: 5},
		{event: "SessionStart", command: "record", timeout: 5},
		{event: "PostToolUse", matcher: "Agent|Skill|Bash|Edit|Write|MultiEdit|ExitPlanMode", command: "record", timeout: 5},
		{event: "PostToolUseFailure", matcher: "Agent|Skill|Bash|Edit|Write|MultiEdit", command: "record", timeout: 5},
		{event: "SubagentStart", command: "record", timeout: 5},
		{event: "SubagentStop", command: "record", timeout: 5},
		{event: "Stop", command: "record", timeout: 5},
		{event: "SessionEnd", command: "record", timeout: 5},
		{event: "PermissionDenied", command: "record", timeout: 5},
	}
	groups := 0
	for _, list := range parsed.Hooks {
		groups += len(list)
	}
	if groups != len(tests) {
		t.Fatalf("the drop-in holds %d hook groups, want %d: %+v", groups, len(tests), parsed.Hooks)
	}
	for _, tt := range tests {
		t.Run(tt.event+" "+tt.command, func(t *testing.T) {
			want := hookHandler{Type: "command", Command: oba + " skills hook " + tt.command, Timeout: tt.timeout, StatusMessage: tt.statusMessage}
			for _, group := range parsed.Hooks[tt.event] {
				if len(group.Hooks) == 1 && group.Hooks[0] == want && group.Matcher == tt.matcher {
					return
				}
			}
			t.Fatalf("%s holds no group %q with matcher %q: %+v", tt.event, want.Command, tt.matcher, parsed.Hooks[tt.event])
		})
	}
	if parsed.StatusLine != (statusLine{Type: "command", Command: oba + " skills statusline"}) {
		t.Fatalf("statusLine = %+v", parsed.StatusLine)
	}
}

func TestRenderManaged_isStableAndQuotesTheObaPath(t *testing.T) {
	first, err := RenderManaged("/Users/dev/my tools/oba")
	if err != nil {
		t.Fatal(err)
	}
	second, err := RenderManaged("/Users/dev/my tools/oba")
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Equal(first, second) {
		t.Fatal("two renderings of the same oba path differ")
	}
	parsed, _ := renderDropIn(t, "/Users/dev/my tools/oba")
	if got := parsed.StatusLine.Command; got != "'/Users/dev/my tools/oba' skills statusline" {
		t.Fatalf("statusLine command = %q", got)
	}
	if _, err := RenderManaged("bin/oba"); err == nil {
		t.Fatal("rendered a drop-in with a relative oba path")
	}
}

// TestRenderManaged_keepsTheLaptopDropInByteForByte pins the drop-in a laptop installs. doctor
// compares the installed drop-in with this rendering, so any change in its bytes reports every
// installed drop-in as stale until oba skills install --managed runs again.
func TestRenderManaged_keepsTheLaptopDropInByteForByte(t *testing.T) {
	want, err := os.ReadFile(filepath.Join("testdata", "managed-drop-in.json"))
	if err != nil {
		t.Fatal(err)
	}

	_, got := renderDropIn(t, "/Users/dev/my tools/oba")

	if !bytes.Equal(got, want) {
		t.Fatalf("the laptop drop-in changed:\n%s\nwant testdata/managed-drop-in.json:\n%s", got, want)
	}
	if bytes.Contains(got, []byte("onFailure")) {
		t.Fatalf("the laptop drop-in sets onFailure:\n%s", got)
	}
}

func TestBuildManaged_stagesIntoTheTempFolderAndNeverTouchesTheManagedFolder(t *testing.T) {
	opts := testOptions(t)
	tempDir := t.TempDir()
	plan, err := BuildManaged(opts)
	if err != nil {
		t.Fatal(err)
	}
	if plan.Path != filepath.Join(opts.ManagedDir, "50-skills.json") {
		t.Fatalf("path = %s", plan.Path)
	}

	staged, err := plan.Stage(tempDir)
	if err != nil {
		t.Fatal(err)
	}

	if filepath.Dir(staged) != tempDir {
		t.Fatalf("staged %s outside the temp folder %s", staged, tempDir)
	}
	if got := readFile(t, staged); got != string(plan.Content) {
		t.Fatalf("staged content = %s", got)
	}
	info, err := os.Stat(staged)
	if err != nil {
		t.Fatal(err)
	}
	if info.Mode().Perm() != 0o600 {
		t.Fatalf("staged mode = %v, want 0600", info.Mode().Perm())
	}
	if _, err := os.Stat(opts.ManagedDir); !os.IsNotExist(err) {
		t.Fatalf("the managed folder was touched: %v", err)
	}
}

func TestBuildManaged_refusesAnUnsupportedSystemOrARelativeObaPath(t *testing.T) {
	for _, change := range []func(*Options){
		func(o *Options) { o.GOOS = "windows" },
		func(o *Options) { o.ObaPath = "oba" },
		func(o *Options) { o.ManagedDir = "" },
	} {
		opts := testOptions(t)
		change(&opts)
		if _, err := BuildManaged(opts); err == nil {
			t.Fatalf("built a drop-in for %+v", opts)
		}
	}
}

func TestManagedPlan_installStepRunsOnlyMkdirAndInstallAsRoot(t *testing.T) {
	tests := []struct{ goos, group string }{
		{goos: "darwin", group: "wheel"},
		{goos: "linux", group: "root"},
	}
	for _, tt := range tests {
		t.Run(tt.goos, func(t *testing.T) {
			dir, err := ManagedDir(tt.goos)
			if err != nil {
				t.Fatal(err)
			}
			opts := testOptions(t)
			opts.GOOS, opts.ManagedDir = tt.goos, dir
			plan, err := BuildManaged(opts)
			if err != nil {
				t.Fatal(err)
			}

			step := plan.InstallStep("/tmp/oba-skills-drop-in-1.json")

			parts := strings.Split(step, " && ")
			if len(parts) != 2 {
				t.Fatalf("step = %s, want two commands", step)
			}
			if want := "sudo /bin/mkdir -p " + shellQuote(dir); parts[0] != want {
				t.Fatalf("first command = %s, want %s", parts[0], want)
			}
			want := "sudo /usr/bin/install -m 0644 -o root -g " + tt.group + " /tmp/oba-skills-drop-in-1.json " + shellQuote(filepath.Join(dir, "50-skills.json"))
			if parts[1] != want {
				t.Fatalf("second command = %s, want %s", parts[1], want)
			}
			if strings.Contains(step, "oba skills") || strings.Count(step, "sudo ") != 2 {
				t.Fatalf("step = %s runs more than the two system binaries", step)
			}
		})
	}
}

func TestRemoveManagedStep_runsOnlyRm(t *testing.T) {
	dir, err := ManagedDir("darwin")
	if err != nil {
		t.Fatal(err)
	}
	if got, want := RemoveManagedStep(dir), "sudo /bin/rm -f '/Library/Application Support/ClaudeCode/managed-settings.d/50-skills.json'"; got != want {
		t.Fatalf("remove step = %s, want %s", got, want)
	}
}

func TestManagedDir_namesTheFolderOfEachSystem(t *testing.T) {
	tests := []struct {
		goos, want string
		wantErr    bool
	}{
		{goos: "darwin", want: "/Library/Application Support/ClaudeCode/managed-settings.d"},
		{goos: "linux", want: "/etc/claude-code/managed-settings.d"},
		{goos: "windows", wantErr: true},
	}
	for _, tt := range tests {
		got, err := ManagedDir(tt.goos)
		if (err != nil) != tt.wantErr || got != tt.want {
			t.Fatalf("ManagedDir(%s) = %q, %v", tt.goos, got, err)
		}
	}
}

func TestRefuseRoot_refusesOnlyTheRootUser(t *testing.T) {
	err := RefuseRoot(0)
	if err == nil || !strings.Contains(err.Error(), "run oba skills install as your own user, without sudo") {
		t.Fatalf("RefuseRoot(0) = %v", err)
	}
	if err := RefuseRoot(501); err != nil {
		t.Fatalf("RefuseRoot(501) = %v", err)
	}
}

func TestLoadInForce_readsTheProofAndRefusesAMalformedOne(t *testing.T) {
	sha := strings.Repeat("0f", 32)
	tests := []struct {
		name    string
		content string
		wantOK  bool
		wantErr bool
	}{
		{name: "no proof"},
		{name: "a valid proof", content: `{"dropInSha256":"` + sha + `","provedAt":"2026-11-23T10:00:00Z"}`, wantOK: true},
		{name: "not JSON", content: `{"dropInSha256":`, wantErr: true},
		{name: "upper-case hex", content: `{"dropInSha256":"` + strings.ToUpper(sha) + `","provedAt":"2026-11-23T10:00:00Z"}`, wantErr: true},
		{name: "no provedAt", content: `{"dropInSha256":"` + sha + `"}`, wantErr: true},
		{name: "a provedAt that is not RFC 3339", content: `{"dropInSha256":"` + sha + `","provedAt":"yesterday"}`, wantErr: true},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			path := filepath.Join(t.TempDir(), InForceName)
			if tt.content != "" {
				write(t, path, tt.content)
			}
			proof, ok, err := LoadInForce(path)
			if ok != tt.wantOK || (err != nil) != tt.wantErr {
				t.Fatalf("LoadInForce = %+v, %v, %v", proof, ok, err)
			}
			if ok && (proof.DropInSha256 != sha || proof.ProvedAt.IsZero()) {
				t.Fatalf("proof = %+v", proof)
			}
		})
	}
}

// settingsKeys parses rendered settings and returns their top-level keys in order.
func settingsKeys(t *testing.T, content []byte) []string {
	t.Helper()
	decoder := json.NewDecoder(bytes.NewReader(content))
	if token, err := decoder.Token(); err != nil || token != json.Delim('{') {
		t.Fatalf("the settings are not a JSON object: %v\n%s", err, content)
	}
	var keys []string
	for decoder.More() {
		token, err := decoder.Token()
		if err != nil {
			t.Fatal(err)
		}
		keys = append(keys, token.(string))
		var skip json.RawMessage
		if err := decoder.Decode(&skip); err != nil {
			t.Fatal(err)
		}
	}
	return keys
}

// cloudRenderers are the renderers of the two kinds of cloud settings, by name.
var cloudRenderers = []struct {
	name   string
	render func() ([]byte, error)
	// cloudPolicy is whether these are the cloud policy's entries, which require the marker and set
	// onFailure block at PreToolUse, UserPromptSubmit and UserPromptExpansion.
	cloudPolicy bool
}{
	{name: "server-managed settings", render: RenderServerManaged},
	{name: "cloud policy", render: RenderCloudPolicy, cloudPolicy: true},
}

func render(t *testing.T, renderer func() ([]byte, error)) []byte {
	t.Helper()
	content, err := renderer()
	if err != nil {
		t.Fatal(err)
	}
	return content
}

func TestRenderServerManaged_holdsMergeNoAttributionAndTheHooksOnly(t *testing.T) {
	content := render(t, RenderServerManaged)

	if got := strings.Join(settingsKeys(t, content), ","); got != "managedSourcesBehavior,attribution,hooks" {
		t.Fatalf("keys = %s, want managedSourcesBehavior, attribution and hooks only, so no statusLine and no claudeMd", got)
	}
	var settings struct {
		ManagedSourcesBehavior string          `json:"managedSourcesBehavior"`
		Attribution            json.RawMessage `json:"attribution"`
	}
	if err := json.Unmarshal(content, &settings); err != nil {
		t.Fatal(err)
	}
	if settings.ManagedSourcesBehavior != "merge" {
		t.Fatalf("managedSourcesBehavior = %q, want merge", settings.ManagedSourcesBehavior)
	}
	if got := compactJSON(t, settings.Attribution); got != `{"commit":"","pr":"","sessionUrl":false}` {
		t.Fatalf("attribution = %s", got)
	}
}

// TestRenderCloudPolicy_holdsThePermissionLocksManagedHooksOnlyNoAttributionAndTheHooks checks the
// keys of the cloud policy and their values: bypass mode disabled, a denial instead of every
// permission prompt, every deny rule (the GitHub calls an agent may not make, REST writes of refs,
// tags, files, releases and merges, a branch rename, a gh alias, any call to the GitHub API host, a
// forced push with the flag before or after the refspec, the start of another cloud session, the
// attachment of another repository, every edit of agent configuration and every change of the policy, the marker and the hooks'
// oba), managed permission rules and hooks only, and empty attribution.
func TestRenderCloudPolicy_holdsThePermissionLocksManagedHooksOnlyNoAttributionAndTheHooks(t *testing.T) {
	content := render(t, RenderCloudPolicy)

	want := "permissions,allowManagedPermissionRulesOnly,allowManagedHooksOnly,attribution,hooks"
	if got := strings.Join(settingsKeys(t, content), ","); got != want {
		t.Fatalf("keys = %s, want %s", got, want)
	}
	var policy struct {
		Permissions                     json.RawMessage `json:"permissions"`
		AllowManagedPermissionRulesOnly json.RawMessage `json:"allowManagedPermissionRulesOnly"`
		AllowManagedHooksOnly           json.RawMessage `json:"allowManagedHooksOnly"`
		Attribution                     json.RawMessage `json:"attribution"`
	}
	if err := json.Unmarshal(content, &policy); err != nil {
		t.Fatal(err)
	}
	wantPermissions := `{"disableBypassPermissionsMode":"disable","denyInsteadOfPrompting":true,"deny":["Bash(gh api *pulls/*/reviews*)",` +
		`"Bash(gh api *pulls/*/merge*)","Bash(gh api *rulesets*)","Bash(gh api *branches/*/protection*)",` +
		`"Bash(gh api */dispatches*)","Bash(gh api *actions/workflows/*/disable*)",` +
		`"Bash(gh api *actions/workflows/*/enable*)","Bash(gh api *actions/runs/*/rerun*)",` +
		`"Bash(gh api *actions/runs/*cancel*)","Bash(gh api *actions/jobs/*/rerun*)","Bash(gh api */hooks*)",` +
		`"Bash(gh api *orgs/*/repos*)","Bash(gh api *user/repos*)","Bash(gh api */generate*)",` +
		`"Bash(gh api */forks*)","Bash(gh api *graphql*)",` +
		// The REST writes of a ref, a tag, a release, a file and a merge.
		`"Bash(gh api *git/refs*)","Bash(gh api *git/tags*)","Bash(gh api *releases*)","Bash(gh api *contents/*)",` +
		`"Bash(gh api *merges*)","Bash(gh api *update-branch*)","Bash(gh release *)",` +
		`"Bash(gh pr review*)","Bash(gh pr merge*)","Bash(gh workflow *)","Bash(gh run rerun*)",` +
		`"Bash(gh run cancel*)","Bash(gh repo create*)",` +
		// A branch rename, a gh alias that hides a refused command, and any call to the GitHub API
		// host, such as by curl.
		`"Bash(gh api *branches/*/rename*)","Bash(gh alias *)","Bash(* api.github.com*)",` +
		`"Bash(git push --force*)","Bash(git push -f*)","Bash(git push * +*)",` +
		// The force flags placed after the remote or the refspec.
		`"Bash(git push * --force*)","Bash(git push * -f *)","Bash(git push * -f)",` +
		// The start of another cloud session, under the flag's current and older name.
		`"Bash(*claude *--cloud*)","Bash(*claude *--remote*)",` +
		// The attachment of another repository to the session under each name of the server, and
		// the tool that changes cloud scheduled tasks.
		`"mcp__Claude_Code_Remote__add_repo","mcp__claude-code-remote__add_repo",` +
		`"mcp__bf7c680d-5fdc-5ef4-b4a0-abadb619bf0a__add_repo",` +
		`"mcp__Claude_Code_Remote__register_repo_root","mcp__claude-code-remote__register_repo_root",` +
		`"mcp__bf7c680d-5fdc-5ef4-b4a0-abadb619bf0a__register_repo_root","RemoteTrigger",` +
		// The paths AgentConfigPathMatcher of the API names as agent configuration, one rule each.
		`"Edit(.github/**)","Edit(**/.agents/**)","Edit(**/.claude/**)","Edit(**/.skills/**)","Edit(**/.codex/**)",` +
		`"Edit(**/AGENTS.md)","Edit(**/CLAUDE.md)","Edit(**/CLAUDE.local.md)","Edit(**/.mcp.json)",` +
		// The managed settings, the marker and the oba of the hooks, as absolute paths and as the
		// argument of a command.
		`"Edit(//etc/claude-code/**)","Edit(//etc/oba-skills/**)","Edit(//usr/local/bin/oba)",` +
		`"Bash(* /etc/claude-code*)","Bash(* /etc/oba-skills*)","Bash(* /usr/local/bin/oba*)"]}`
	if got := compactJSON(t, policy.Permissions); got != wantPermissions {
		t.Fatalf("permissions = %s, want %s", got, wantPermissions)
	}
	if string(policy.AllowManagedPermissionRulesOnly) != "true" || string(policy.AllowManagedHooksOnly) != "true" {
		t.Fatalf("allowManagedPermissionRulesOnly = %s, allowManagedHooksOnly = %s, want both true",
			policy.AllowManagedPermissionRulesOnly, policy.AllowManagedHooksOnly)
	}
	if got := compactJSON(t, policy.Attribution); got != `{"commit":"","pr":"","sessionUrl":false}` {
		t.Fatalf("attribution = %s", got)
	}
}

// TestRenderCloudPolicy_deniesAttachingAnotherRepositoryAndChangingScheduledTasks checks that the
// printed cloud policy refuses both tools that attach another repository to a cloud session, which
// would give the session push access outside its pull request, under each of the three names of
// the Claude Code Remote server, and RemoteTrigger, which could rewrite the routine that starts the
// session.
func TestRenderCloudPolicy_deniesAttachingAnotherRepositoryAndChangingScheduledTasks(t *testing.T) {
	var policy struct {
		Permissions struct {
			Deny []string `json:"deny"`
		} `json:"permissions"`
	}
	if err := json.Unmarshal(render(t, RenderCloudPolicy), &policy); err != nil {
		t.Fatal(err)
	}
	for _, rule := range []string{
		"mcp__Claude_Code_Remote__add_repo",
		"mcp__claude-code-remote__add_repo",
		"mcp__bf7c680d-5fdc-5ef4-b4a0-abadb619bf0a__add_repo",
		"mcp__Claude_Code_Remote__register_repo_root",
		"mcp__claude-code-remote__register_repo_root",
		"mcp__bf7c680d-5fdc-5ef4-b4a0-abadb619bf0a__register_repo_root",
		"RemoteTrigger",
	} {
		if !slices.Contains(policy.Permissions.Deny, rule) {
			t.Errorf("deny = %v, want it to hold %s", policy.Permissions.Deny, rule)
		}
	}
}

func compactJSON(t *testing.T, raw json.RawMessage) string {
	t.Helper()
	var buf bytes.Buffer
	if err := json.Compact(&buf, raw); err != nil {
		t.Fatalf("%s: %v", raw, err)
	}
	return buf.String()
}

// cloudHookEntry is one hook entry of the cloud settings, flattened.
type cloudHookEntry struct {
	event, matcher, command, onFailure string
	timeout                            int
}

func cloudHookEntries(t *testing.T, content []byte) []cloudHookEntry {
	t.Helper()
	var settings struct {
		Hooks json.RawMessage `json:"hooks"`
	}
	if err := json.Unmarshal(content, &settings); err != nil {
		t.Fatal(err)
	}
	var entries []cloudHookEntry
	for _, event := range settingsKeys(t, settings.Hooks) {
		var hooks map[string][]hookGroup
		if err := json.Unmarshal(settings.Hooks, &hooks); err != nil {
			t.Fatal(err)
		}
		for _, group := range hooks[event] {
			if len(group.Hooks) != 1 || group.Hooks[0].Type != "command" {
				t.Fatalf("%s holds the group %+v, want one command hook", event, group)
			}
			handler := group.Hooks[0]
			entries = append(entries, cloudHookEntry{
				event: event, matcher: group.Matcher, command: handler.Command, onFailure: handler.OnFailure, timeout: handler.Timeout,
			})
		}
	}
	return entries
}

// TestCloudSettings_wrapEveryEntryOfTheDropInWithTheCloudRecordTimeouts checks that both kinds of
// cloud settings hold every entry of the laptop drop-in but the plan gate, which waits for a person
// a cloud run does not have, each wrapped in the marker and oba tests,
// with the cloud record timeouts: the server-managed entries exit 0 without the marker, the cloud
// policy's refuse without it and set onFailure block where a failure can block.
func TestCloudSettings_wrapEveryEntryOfTheDropInWithTheCloudRecordTimeouts(t *testing.T) {
	const oba = "/usr/local/bin/oba"
	laptop, err := RenderManaged(oba)
	if err != nil {
		t.Fatal(err)
	}
	laptopEntries := cloudHookEntries(t, laptop)
	for _, renderer := range cloudRenderers {
		t.Run(renderer.name, func(t *testing.T) {
			var want []cloudHookEntry
			for _, entry := range laptopEntries {
				subcommand := strings.TrimPrefix(entry.command, oba+" skills hook ")
				if subcommand == "plan-gate" {
					continue
				}
				missingStatus := "2"
				if entry.event == "Stop" || entry.event == "SubagentStop" {
					missingStatus = "1"
				}
				markerTest := "[ -e /etc/oba-skills/cloud ] || exit 0; "
				if renderer.cloudPolicy {
					markerTest = "[ -e /etc/oba-skills/cloud ] || { printf 'oba skills: %s is missing; " +
						"the setup script of this environment did not write it\\n' /etc/oba-skills/cloud >&2; exit " + missingStatus + "; }; "
				}
				entry.command = markerTest + "[ -x /usr/local/bin/oba ] || { printf 'oba skills: %s is missing; " +
					"the setup script of this environment did not install it\\n' /usr/local/bin/oba >&2; exit " + missingStatus + "; }; " +
					"exec /usr/local/bin/oba skills hook " + subcommand
				if subcommand == "record" && entry.event == "Stop" {
					entry.timeout = 25
				}
				if renderer.cloudPolicy &&
					(entry.event == "PreToolUse" || entry.event == "UserPromptSubmit" || entry.event == "UserPromptExpansion") {
					entry.onFailure = "block"
				}
				want = append(want, entry)
			}

			got := cloudHookEntries(t, render(t, renderer.render))

			if len(got) != len(want) {
				t.Fatalf("%d hook entries, want the %d of the drop-in: %+v", len(got), len(want), got)
			}
			for i := range want {
				if got[i] != want[i] {
					t.Fatalf("entry %d = %+v, want %+v", i, got[i], want[i])
				}
			}
		})
	}
}

func TestCloudSettings_giveTheStopAndSessionEndRecordHooks25And5Seconds(t *testing.T) {
	for _, renderer := range cloudRenderers {
		t.Run(renderer.name, func(t *testing.T) {
			timeouts := map[string]int{}
			for _, entry := range cloudHookEntries(t, render(t, renderer.render)) {
				if strings.HasSuffix(entry.command, "; exec /usr/local/bin/oba skills hook record") {
					timeouts[entry.event] = entry.timeout
				}
			}
			if timeouts["Stop"] != 25 || timeouts["SessionEnd"] != 5 {
				t.Fatalf("record timeouts = %v, want Stop 25 and SessionEnd 5", timeouts)
			}
		})
	}
}

// handlerFields returns every hook handler of the rendered settings by event, each with its
// fields as written, so a test can tell a field left out from one set to its zero value.
func handlerFields(t *testing.T, content []byte) map[string][]map[string]json.RawMessage {
	t.Helper()
	var settings struct {
		Hooks map[string][]struct {
			Hooks []map[string]json.RawMessage `json:"hooks"`
		} `json:"hooks"`
	}
	if err := json.Unmarshal(content, &settings); err != nil {
		t.Fatal(err)
	}
	handlers := map[string][]map[string]json.RawMessage{}
	for event, groups := range settings.Hooks {
		for _, group := range groups {
			handlers[event] = append(handlers[event], group.Hooks...)
		}
	}
	for _, event := range []string{"PreToolUse", "UserPromptSubmit", "UserPromptExpansion", "Stop", "SubagentStop", "SessionEnd"} {
		if len(handlers[event]) == 0 {
			t.Fatalf("no %s entry", event)
		}
	}
	return handlers
}

func TestRenderCloudPolicy_blocksTheToolCallThePromptAndTheExpansionWhenAHookFails(t *testing.T) {
	blocking := map[string]bool{"PreToolUse": true, "UserPromptSubmit": true, "UserPromptExpansion": true}

	handlers := handlerFields(t, render(t, RenderCloudPolicy))

	for event, eventHandlers := range handlers {
		for _, handler := range eventHandlers {
			onFailure, set := handler["onFailure"]
			switch {
			case blocking[event] && string(onFailure) != `"block"`:
				t.Fatalf("%s sets onFailure %s, want \"block\"", event, onFailure)
			case !blocking[event] && set:
				t.Fatalf("%s sets onFailure %s, want it left out", event, onFailure)
			}
		}
	}
}

// TestRenderServerManaged_setsNoOnFailure guards the laptops: the server-managed settings reach
// every one of them, where onFailure block would turn an entry the shell cannot run into a
// blocked prompt.
func TestRenderServerManaged_setsNoOnFailure(t *testing.T) {
	content := render(t, RenderServerManaged)

	for event, eventHandlers := range handlerFields(t, content) {
		for _, handler := range eventHandlers {
			if onFailure, set := handler["onFailure"]; set {
				t.Fatalf("%s sets onFailure %s, want it left out", event, onFailure)
			}
		}
	}
	if bytes.Contains(content, []byte("onFailure")) {
		t.Fatalf("the server-managed settings name onFailure:\n%s", content)
	}
}

func TestCloudSettings_areByteIdenticalOnEveryRun(t *testing.T) {
	for _, renderer := range cloudRenderers {
		t.Run(renderer.name, func(t *testing.T) {
			first := render(t, renderer.render)
			for range 20 {
				if next := render(t, renderer.render); !bytes.Equal(first, next) {
					t.Fatalf("two renderings differ:\n%s\n%s", first, next)
				}
			}
		})
	}
}

// fakeOba writes an oba at path that records its process id, its arguments and its input next to
// it, and exits 7.
func fakeOba(t *testing.T, path string) (pidFile, argsFile, inputFile string) {
	t.Helper()
	dir := t.TempDir()
	pidFile, argsFile, inputFile = filepath.Join(dir, "pid"), filepath.Join(dir, "args"), filepath.Join(dir, "input")
	write(t, path, "#!/bin/sh\nprintf '%s' \"$$\" > '"+pidFile+"'\nprintf '%s|' \"$@\" > '"+argsFile+"'\n"+
		"cat > '"+inputFile+"'\nexit 7\n")
	if err := os.Chmod(path, 0o700); err != nil {
		t.Fatal(err)
	}
	return pidFile, argsFile, inputFile
}

// runCloudHook runs command as Claude Code runs a command hook, with sh -c and the event on
// stdin, and returns the process id of the shell, its stderr and its exit status.
func runCloudHook(t *testing.T, command string) (int, string, int) {
	t.Helper()
	var stderr bytes.Buffer
	cmd := exec.Command("sh", "-c", command)
	cmd.Stdin = strings.NewReader(`{"hook_event_name":"Stop"}`)
	cmd.Stderr = &stderr
	err := cmd.Run()
	var exitErr *exec.ExitError
	switch {
	case err == nil:
		return cmd.Process.Pid, stderr.String(), 0
	case errors.As(err, &exitErr):
		return cmd.Process.Pid, stderr.String(), exitErr.ExitCode()
	}
	t.Fatalf("sh did not run: %v", err)
	return 0, "", 0
}

// TestCloudHookCommand_runsObaOnlyWithTheMarkerAndRefusesWithoutOba checks an entry that does not
// require the marker, as the server-managed settings render it: it does nothing without the marker,
// replaces the shell with oba when both exist, and exits 2 with a line on stderr when oba is missing
// or cannot run.
func TestCloudHookCommand_runsObaOnlyWithTheMarkerAndRefusesWithoutOba(t *testing.T) {
	dir := filepath.Join(t.TempDir(), "a b's dir")
	marker, oba := filepath.Join(dir, "cloud"), filepath.Join(dir, "bin", "oba")
	command := cloudHookCommand(marker, oba, "PreToolUse", "record", false)

	t.Run("without the marker it exits 0 and runs nothing", func(t *testing.T) {
		_, argsFile, _ := fakeOba(t, oba)

		_, stderr, status := runCloudHook(t, command)

		if status != 0 || stderr != "" {
			t.Fatalf("exit status %d, stderr %q, want 0 and nothing", status, stderr)
		}
		if _, err := os.Stat(argsFile); !os.IsNotExist(err) {
			t.Fatalf("oba ran without the marker: %v", err)
		}
	})

	write(t, marker, "1.2.3\n")

	t.Run("with the marker it execs oba with the hook's input", func(t *testing.T) {
		pidFile, argsFile, inputFile := fakeOba(t, oba)

		pid, stderr, status := runCloudHook(t, command)

		if status != 7 || stderr != "" {
			t.Fatalf("exit status %d, stderr %q, want the 7 of oba and nothing", status, stderr)
		}
		if got := readFile(t, argsFile); got != "skills|hook|record|" {
			t.Fatalf("oba got %q", got)
		}
		if got := readFile(t, inputFile); got != `{"hook_event_name":"Stop"}` {
			t.Fatalf("oba read %q", got)
		}
		if got := readFile(t, pidFile); got != strconv.Itoa(pid) {
			t.Fatalf("oba ran as process %s, not in place of the shell %d", got, pid)
		}
	})

	wantStderr := "oba skills: " + oba + " is missing; the setup script of this environment did not install it\n"
	t.Run("with the marker and an oba that cannot run it exits 2", func(t *testing.T) {
		fakeOba(t, oba)
		if err := os.Chmod(oba, 0o600); err != nil {
			t.Fatal(err)
		}

		_, stderr, status := runCloudHook(t, command)

		if status != 2 || stderr != wantStderr {
			t.Fatalf("exit status %d, stderr %q, want 2 and %q", status, stderr, wantStderr)
		}
	})

	t.Run("with the marker and no oba it exits 2", func(t *testing.T) {
		if err := os.Remove(oba); err != nil {
			t.Fatal(err)
		}

		_, stderr, status := runCloudHook(t, command)

		if status != 2 || stderr != wantStderr {
			t.Fatalf("exit status %d, stderr %q, want 2 and %q", status, stderr, wantStderr)
		}
	})
}

func TestCloudSettings_letAStopEndWithoutObaAndBlockEveryOtherEvent(t *testing.T) {
	dir := filepath.Join(t.TempDir(), "a b's dir")
	marker, oba := filepath.Join(dir, "cloud"), filepath.Join(dir, "bin", "oba")
	write(t, marker, "1.2.3\n")
	wantStderr := "oba skills: " + oba + " is missing; the setup script of this environment did not install it\n"

	for _, renderer := range cloudRenderers {
		t.Run(renderer.name, func(t *testing.T) {
			ran := map[string]bool{}
			for _, entry := range cloudHookEntries(t, render(t, renderer.render)) {
				command := strings.ReplaceAll(entry.command, CloudMarkerPath, shellQuote(marker))
				command = strings.ReplaceAll(command, CloudObaPath, shellQuote(oba))
				want := 2
				if entry.event == "Stop" || entry.event == "SubagentStop" {
					want = 1
				}

				_, stderr, status := runCloudHook(t, command)

				if status != want || stderr != wantStderr {
					t.Fatalf("%s without oba: exit status %d, stderr %q, want %d and %q",
						entry.event, status, stderr, want, wantStderr)
				}
				ran[entry.event] = true
			}
			for _, event := range []string{"Stop", "SubagentStop", "SessionEnd", "PreToolUse"} {
				if !ran[event] {
					t.Fatalf("no %s entry ran", event)
				}
			}
		})
	}
}

// TestCloudSettings_withoutTheMarkerTheCloudPolicyRefusesAndTheServerManagedSettingsDoNothing
// checks every rendered entry with an oba in place and the marker gone: an entry of the cloud
// policy names the missing marker on stderr and exits 2, or 1 at Stop and SubagentStop, and runs
// no oba, because only a session that removed the marker leaves the policy without it; an entry of
// the server-managed settings, which also reach laptops, exits 0 in silence.
func TestCloudSettings_withoutTheMarkerTheCloudPolicyRefusesAndTheServerManagedSettingsDoNothing(t *testing.T) {
	dir := filepath.Join(t.TempDir(), "a b's dir")
	marker, oba := filepath.Join(dir, "cloud"), filepath.Join(dir, "bin", "oba")
	_, argsFile, _ := fakeOba(t, oba)
	wantStderr := "oba skills: " + marker + " is missing; the setup script of this environment did not write it\n"

	for _, renderer := range cloudRenderers {
		t.Run(renderer.name, func(t *testing.T) {
			ran := map[string]bool{}
			for _, entry := range cloudHookEntries(t, render(t, renderer.render)) {
				command := strings.ReplaceAll(entry.command, CloudMarkerPath, shellQuote(marker))
				command = strings.ReplaceAll(command, CloudObaPath, shellQuote(oba))
				wantStatus, wantErr := 0, ""
				if renderer.cloudPolicy {
					// The cloud policy refuses like a missing oba: blocking where that blocks the
					// action, a non-blocking error where blocking would keep the session running.
					wantStatus, wantErr = 2, wantStderr
					if entry.event == "Stop" || entry.event == "SubagentStop" {
						wantStatus = 1
					}
				}

				_, stderr, status := runCloudHook(t, command)

				if status != wantStatus || stderr != wantErr {
					t.Fatalf("%s without the marker: exit status %d, stderr %q, want %d and %q",
						entry.event, status, stderr, wantStatus, wantErr)
				}
				ran[entry.event] = true
			}
			if _, err := os.Stat(argsFile); !os.IsNotExist(err) {
				t.Fatalf("oba ran without the marker: %v", err)
			}
			for _, event := range []string{"Stop", "SubagentStop", "SessionEnd", "PreToolUse"} {
				if !ran[event] {
					t.Fatalf("no %s entry ran", event)
				}
			}
		})
	}
}
