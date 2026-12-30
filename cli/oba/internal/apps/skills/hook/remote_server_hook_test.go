package hook

import (
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
)

// remoteServerNames are the three names the control plane registers its Claude Code Remote server
// under, written out here so that a changed list in the install package fails these tests.
var remoteServerNames = []string{"Claude_Code_Remote", "claude-code-remote", "bf7c680d-5fdc-5ef4-b4a0-abadb619bf0a"}

// remoteToolCall is the PreToolUse event of a call of tool in dir.
func remoteToolCall(dir, tool string) map[string]any {
	return map[string]any{"cwd": dir, "session_id": "remote-1", "hook_event_name": "PreToolUse",
		"tool_name": tool, "tool_input": map[string]any{}}
}

// TestPreToolUse_aCloudSessionIsRefusedTheRemoteServerToolsItDoesNotKeep checks that in a cloud
// session the hook refuses, under each name of the Claude Code Remote server, a tool it does not
// know and the repository tools that attach another repository, with the reason that names what
// the session may use the server for.
func TestPreToolUse_aCloudSessionIsRefusedTheRemoteServerToolsItDoesNotKeep(t *testing.T) {
	for _, server := range remoteServerNames {
		for _, tool := range []string{"unknown_tool", "add_repo", "register_repo_root", ""} {
			name := "mcp__" + server + "__" + tool
			t.Run(name, func(t *testing.T) {
				repo, _ := recordEnv(t, false)
				t.Setenv(machine.EnvRemote, "true")

				stdout, _, err := runHook(t, "pre-tool-use", remoteToolCall(repo, name))

				if err != nil || refusalOf(t, stdout) != remoteToolRefusal {
					t.Fatalf("err = %v, stdout = %q; want the refusal %q", err, stdout, remoteToolRefusal)
				}
			})
		}
	}
}

// TestPreToolUse_aCloudSessionKeepsTheRemoteServerToolsItsLoopNeeds checks that in a cloud session
// the hook lets through, under each name of the Claude Code Remote server, the two tools that
// follow pull request activity and the two that only read repository access, and a tool of
// another server whose name only starts like one of them.
func TestPreToolUse_aCloudSessionKeepsTheRemoteServerToolsItsLoopNeeds(t *testing.T) {
	names := []string{"mcp__claude-code-remote-extra__add_repo", "mcp__claude_code_remote__add_repo"}
	for _, server := range remoteServerNames {
		for _, tool := range []string{"subscribe_pr_activity", "unsubscribe_pr_activity", "check_repo_access", "list_repos"} {
			names = append(names, "mcp__"+server+"__"+tool)
		}
	}
	for _, name := range names {
		t.Run(name, func(t *testing.T) {
			repo, _ := recordEnv(t, false)
			t.Setenv(machine.EnvRemote, "true")

			stdout, _, err := runHook(t, "pre-tool-use", remoteToolCall(repo, name))

			if err != nil || refusalOf(t, stdout) != "" {
				t.Fatalf("err = %v, stdout = %q; want nothing refused", err, stdout)
			}
		})
	}
}

// TestPreToolUse_aLaptopIsNotRefusedAnyRemoteServerTool checks that on a laptop the hook refuses
// no tool under the names of the Claude Code Remote server, because a person works there.
func TestPreToolUse_aLaptopIsNotRefusedAnyRemoteServerTool(t *testing.T) {
	for _, server := range remoteServerNames {
		for _, tool := range []string{"unknown_tool", "add_repo", "subscribe_pr_activity"} {
			name := "mcp__" + server + "__" + tool
			t.Run(name, func(t *testing.T) {
				repo, _ := recordEnv(t, false)

				stdout, _, err := runHook(t, "pre-tool-use", remoteToolCall(repo, name))

				if err != nil || refusalOf(t, stdout) != "" {
					t.Fatalf("err = %v, stdout = %q; want nothing refused", err, stdout)
				}
			})
		}
	}
}
