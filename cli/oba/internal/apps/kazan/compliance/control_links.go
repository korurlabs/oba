package compliance

import (
	"encoding/json"
	"fmt"
	"reflect"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// requirementIDsField is the key of the control update request that carries the control's full set
// of requirement links over every framework. The API replaces the set with what it gets, so a body
// without the current links would unlink them.
const requirementIDsField = "requirementIds"

// ControlRequirementIDs returns the ids of every requirement control controlID is linked to, over
// every framework, in the API's order. The control as the API sends it carries no links, so they are
// read from the requirement list, whose rows name their controls. The read stays out of --json.
func ControlRequirementIDs(c *client.Client, controlID string) ([]string, error) {
	requirements, err := c.Unrecorded().ListComplianceRequirements(client.ComplianceRequirementQuery{})
	if err != nil {
		return nil, err
	}
	return linkedRequirementIDs(requirements, controlID), nil
}

// linkedRequirementIDs returns the ids of the requirements whose row names control controlID, in
// the order of requirements; never nil, so a control without links is sent as [].
func linkedRequirementIDs(requirements []client.ComplianceRequirement, controlID string) []string {
	ids := []string{}
	for _, r := range requirements {
		if linksControl(r, controlID) {
			ids = append(ids, r.ID)
		}
	}
	return ids
}

// linksControl reports whether requirement r names control controlID among its controls.
func linksControl(r client.ComplianceRequirement, controlID string) bool {
	for _, ct := range r.Controls {
		if strings.EqualFold(ct.ID, controlID) {
			return true
		}
	}
	return false
}

// withCurrentLinks adds the control's current requirement ids to stored when the update request
// takes them and the control as read lacks them, so that a field edit sends the links back as they
// are instead of unlinking them.
func withCurrentLinks(c *client.Client, current client.ComplianceControl, stored map[string]json.RawMessage,
	fields []apidocs.Field) error {
	if _, ok := stored[requirementIDsField]; ok || !hasField(fields, requirementIDsField) {
		return nil
	}
	ids, err := ControlRequirementIDs(c, current.ID)
	if err != nil {
		return err
	}
	raw, err := json.Marshal(ids)
	if err != nil {
		return fmt.Errorf("failed to encode the requirement ids of control %s: %w", guardrail.OneLine(current.Key), err)
	}
	stored[requirementIDsField] = raw
	return nil
}

// hasField reports whether the request schema has a field called name.
func hasField(fields []apidocs.Field, name string) bool {
	for _, field := range fields {
		if field.Name == name {
			return true
		}
	}
	return false
}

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
