package capture

import (
	"reflect"
	"testing"
)

// TestEventFrom_permissionDeniedKeepsTheToolAndTheReasonButNotTheInput checks that a
// PermissionDenied hook input becomes an event that keeps the tool name, the tool use id and the
// reason, and leaves out the tool input, which can hold secrets.
func TestEventFrom_permissionDeniedKeepsTheToolAndTheReasonButNotTheInput(t *testing.T) {
	in := map[string]any{
		"hook_event_name": "PermissionDenied", "cwd": "/repo", "tool_name": "Bash", "tool_use_id": "toolu_1",
		"tool_input": map[string]any{"command": "rm -rf /tmp/build"}, "reason": "[Irreversible Local Destruction]",
	}
	want := map[string]any{
		"at": "2026-12-08T10:00:00Z", "event": "PermissionDenied", "cwd": "/repo", "tool_name": "Bash",
		"tool_use_id": "toolu_1", "reason": "[Irreversible Local Destruction]",
	}
	if got := eventFrom(in, "2026-12-08T10:00:00Z"); !reflect.DeepEqual(got, want) {
		t.Fatalf("event = %v, want %v", got, want)
	}
}
