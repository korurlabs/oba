package compliance

import (
	"encoding/json"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

// The keys of a record as 'get --json' prints it that the update requests do not take. They are
// accepted so that the printed record can be edited and piped back; id and key must still name the
// record the argument names.
const (
	readOnlyID        = "id"
	readOnlyKey       = "key"
	readOnlyNumber    = "number"
	readOnlyUpdatedAt = "updatedAt"
)

// versionField carries the version an update is based on. The API refuses a write against another
// version than the stored one, so a change made by someone else since the read is never undone.
const versionField = "version"

// recordUpdate is one kind of record as its update command handles it.
type recordUpdate struct {
	kind       string   // control, asset, risk, evidence item
	group      string   // the command group: control, asset, risk, evidence
	linkFields []string // the link sets of its update request
}

// check takes the read-only keys out of given and refuses, before any call, a key the update
// request does not know, a missing version and a link set that is not a list of ids. withLinks is
// set when a flag adds a link set or another field, such as a risk's --owner, so that the version alone is not "nothing to update". It returns
// the keys to send and the id and key given, for sameRecord.
func (u recordUpdate) check(given map[string]json.RawMessage, fields []apidocs.Field, withLinks bool) (map[string]json.RawMessage, map[string]json.RawMessage, error) {
	given, refs := splitReadOnly(given, fields)
	if err := apidocs.CheckKeys(given, fields); err != nil {
		return nil, nil, err
	}
	version, ok := given[versionField]
	if !ok || !isVersion(version) {
		return nil, nil, fmt.Errorf("%q is required: the %s's version as "+
			"'oba kazan compliance %s get <%s> --json' prints it", versionField, u.kind, u.group, u.group)
	}
	if len(given) == 1 && !withLinks {
		return nil, nil, terminal.ErrNothingToUpdate
	}
	for _, name := range u.linkFields {
		if ids, ok := given[name]; ok && !isIDList(ids) {
			return nil, nil, fmt.Errorf("%q must be the %s's full list of ids; [] unlinks all", name, u.kind)
		}
	}
	return given, refs, nil
}

// splitReadOnly takes the keys only the read carries out of given, unless the live request schema
// takes them: number and updatedAt are dropped, and id and key are returned apart, for sameRecord.
func splitReadOnly(given map[string]json.RawMessage, fields []apidocs.Field) (map[string]json.RawMessage, map[string]json.RawMessage) {
	known := make(map[string]bool, len(fields))
	for _, field := range fields {
		known[field.Name] = true
	}
	rest := make(map[string]json.RawMessage, len(given))
	refs := map[string]json.RawMessage{}
	for key, value := range given {
		switch {
		case known[key]:
			rest[key] = value
		case key == readOnlyNumber || key == readOnlyUpdatedAt:
		case key == readOnlyID || key == readOnlyKey:
			refs[key] = value
		default:
			rest[key] = value
		}
	}
	return rest, refs
}

// isVersion reports whether value is a whole number of zero or more, as the API's versions are.
func isVersion(value json.RawMessage) bool {
	var v int64
	text := strings.TrimSpace(string(value))
	return text != "" && text[0] >= '0' && text[0] <= '9' && json.Unmarshal(value, &v) == nil
}

// sameRecord refuses an id or a key in the JSON that is not the record the argument names, so a
// printed record piped into the update of another one changes neither.
func (u recordUpdate) sameRecord(id, key string, stored, refs map[string]json.RawMessage) error {
	for _, name := range []string{readOnlyID, readOnlyKey} {
		value, ok := refs[name]
		if !ok {
			continue
		}
		var text string
		if json.Unmarshal(value, &text) != nil || !strings.EqualFold(text, rawText(stored[name])) {
			return fmt.Errorf("the JSON has %s %s, but the argument names %s %s (%s); nothing was changed",
				name, guardrail.OneLine(string(value)), u.kind, guardrail.OneLine(key), id)
		}
	}
	return nil
}

func rawText(value json.RawMessage) string {
	var text string
	if json.Unmarshal(value, &text) != nil {
		return ""
	}
	return text
}

// merge lays given over the stored record: it reports false when every given key already has its
// value, and otherwise returns the body of the PUT.
func (u recordUpdate) merge(raw json.RawMessage, id, key string, given, refs map[string]json.RawMessage, fields []apidocs.Field) (map[string]json.RawMessage, bool, error) {
	stored, err := storedValues(u.kind, raw)
	if err != nil {
		return nil, false, err
	}
	if err := u.sameRecord(id, key, stored, refs); err != nil {
		return nil, false, err
	}
	if !changes(stored, given, u.linkFields) {
		return nil, false, nil
	}
	body, err := mergeUpdate(u.kind, stored, given, fields)
	if err != nil {
		return nil, false, err
	}
	return body, true, nil
}
