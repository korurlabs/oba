package compliance

import (
	"encoding/json"
	"fmt"
	"reflect"
	"strings"
)

// The keys of the update requests that carry a full link set. The API replaces the stored set with
// what it gets, so a body without the current links, as the record's detail has them, would unlink
// them; a missing or null set is refused.
const (
	requirementIDsField   = "requirementIds"
	assetIDsField         = "assetIds"
	vulnerabilityIDsField = "vulnerabilityIds"
	controlIDsField       = "controlIds"
)

// The link sets of each record's update request.
var (
	controlLinkFields  = []string{requirementIDsField, assetIDsField}
	assetLinkFields    = []string{}
	riskLinkFields     = []string{assetIDsField, requirementIDsField, vulnerabilityIDsField}
	evidenceLinkFields = []string{controlIDsField}
	policyLinkFields   = []string{controlIDsField}
)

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

// encodeIDs is ids as the JSON value of a link set, [] for none.
func encodeIDs(ids []string) (json.RawMessage, error) {
	if ids == nil {
		ids = []string{}
	}
	value, err := json.Marshal(ids)
	if err != nil {
		return nil, fmt.Errorf("failed to encode the ids: %w", err)
	}
	return value, nil
}
