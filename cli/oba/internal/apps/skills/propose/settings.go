package propose

import (
	"bytes"
	"encoding/json"
	"fmt"

	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
)

// generatedPermissionKeys are the permission lists Skills writes from PERMISSION guardrails, in the
// order a refusal names them.
var generatedPermissionKeys = []string{"allow", "ask", "deny"}

// settingsProblems are the rules a proposed .claude/settings.json breaks, as Skills refuses them:
// it must be a JSON object, and it must not hold hooks or permissions.allow, ask or deny. Skills
// generates those keys from the guardrails in every release, so a key written into the settings
// source would be replaced or would drift from the guardrail it duplicates. Each key is present
// or not; an empty list counts, as the guardrails own it.
func settingsProblems(path string, content []byte) []string {
	var settings map[string]json.RawMessage
	if err := json.Unmarshal(content, &settings); err != nil || settings == nil {
		return []string{path + ": is not a JSON object"}
	}
	var keys []string
	if _, ok := settings["hooks"]; ok {
		keys = append(keys, "hooks")
	}
	var permissions map[string]json.RawMessage
	// rule-10-no-op -- reason: permissions that are not an object hold no generated list; Skills validates their shape
	if err := json.Unmarshal(settings["permissions"], &permissions); err == nil {
		for _, key := range generatedPermissionKeys {
			if _, ok := permissions[key]; ok {
				keys = append(keys, "permissions."+key)
			}
		}
	}
	problems := make([]string, 0, len(keys))
	for _, key := range keys {
		problems = append(problems, fmt.Sprintf("%s: %s comes from the guardrails; write a PERMISSION or HOOK guardrail instead (see oba skills guardrail --help)", path, key))
	}
	return problems
}

// asDelivered returns the release's own settings when content is exactly what the CLI placed for
// a release whose manifest still carries guardrail deny rules: such a release has the rules merged
// into permissions.deny at delivery, and that merge alone is no change of the proposer. Any other
// content is returned as written, so an edited file is proposed with the merged rules in it and
// refused for its permissions.deny.
func asDelivered(content, base []byte, guardrailDeny []string) ([]byte, error) {
	if len(guardrailDeny) == 0 {
		return content, nil
	}
	merged, err := delivery.MergeDeny(base, guardrailDeny...)
	if err != nil {
		return nil, fmt.Errorf("%s of the release: %w", delivery.SettingsPath, err)
	}
	if bytes.Equal(content, merged) {
		return base, nil
	}
	return content, nil
}
