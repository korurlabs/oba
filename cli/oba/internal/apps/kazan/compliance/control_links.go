package compliance

import (
	"encoding/json"
	"reflect"
	"strings"
)

// requirementIDsField is the key of the control update request that carries the control's full set
// of requirement links over every framework. The API replaces the set with what it gets, so a body
// without the current links, as the control's detail has them, would unlink them.
const requirementIDsField = "requirementIds"

// isIDList reports whether value is a JSON array of strings: the update request refuses a missing or
// null set, and [] is how every link is removed.
func isIDList(value json.RawMessage) bool {
	var ids []string
	text := strings.TrimSpace(string(value))
	return strings.HasPrefix(text, "[") && json.Unmarshal(value, &ids) == nil
}

// sameIDSet reports whether two JSON id lists hold the same ids, order and duplicates ignored, as
// the API reads the set.
func sameIDSet(a, b json.RawMessage) bool {
	var left, right []string
	if json.Unmarshal(a, &left) != nil || json.Unmarshal(b, &right) != nil {
		return false
	}
	return reflect.DeepEqual(idSet(left), idSet(right))
}

// idSet is ids as a set, case ignored, as UUIDs compare.
func idSet(ids []string) map[string]bool {
	set := make(map[string]bool, len(ids))
	for _, id := range ids {
		set[strings.ToLower(id)] = true
	}
	return set
}
