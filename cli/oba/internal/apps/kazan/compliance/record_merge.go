package compliance

import (
	"encoding/json"
	"fmt"
	"reflect"
	"slices"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
)

// jsonNull is the value that clears a nullable field of a PUT body.
var jsonNull = json.RawMessage("null")

// storedValues are the properties of a record as the API sent it, so that an update writes back
// the fields it was not given exactly as they are stored. The detail carries the version and the
// link sets, so the merge sends the links back unless they are given.
func storedValues(kind string, raw json.RawMessage) (map[string]json.RawMessage, error) {
	var values map[string]json.RawMessage
	if err := json.Unmarshal(raw, &values); err != nil {
		return nil, fmt.Errorf("failed to read the stored %s: %w", kind, err)
	}
	return values, nil
}

// changes reports whether any given key other than version differs from the stored value. Values
// are compared as decoded JSON, so spacing and key order do not count as a change; the link sets
// named in linkFields are compared as sets, as the API reads them.
func changes(stored, given map[string]json.RawMessage, linkFields []string) bool {
	for key, value := range given {
		if key == versionField {
			continue
		}
		old, ok := stored[key]
		if slices.Contains(linkFields, key) {
			if !ok || !sameIDSet(old, value) {
				return true
			}
			continue
		}
		if !ok || !sameJSON(old, value) {
			return true
		}
	}
	return false
}

func sameJSON(a, b json.RawMessage) bool {
	var left, right any
	if json.Unmarshal(a, &left) != nil || json.Unmarshal(b, &right) != nil {
		return false
	}
	return reflect.DeepEqual(left, right)
}

// mergeUpdate builds the PUT body: every request field with its stored value and the given keys
// laid over it, null and the given version included. A field the record as read does not carry,
// and that was not given, is refused: the PUT would clear it without the user asking.
func mergeUpdate(kind string, stored, given map[string]json.RawMessage, fields []apidocs.Field) (map[string]json.RawMessage, error) {
	body := make(map[string]json.RawMessage, len(fields))
	for _, field := range fields {
		if value, ok := given[field.Name]; ok {
			body[field.Name] = value
			continue
		}
		value, ok := stored[field.Name]
		if !ok {
			return nil, fmt.Errorf("cannot keep field %q: the %s as read has no such field; give its value", field.Name, kind)
		}
		body[field.Name] = value
	}
	return body, nil
}

// clearUnlessGiven sets each named field of body to null unless it was given: a field that only
// fits the stored value of another one must not be sent back when that one changes.
func clearUnlessGiven(body, given map[string]json.RawMessage, names ...string) {
	for _, name := range names {
		if _, ok := given[name]; ok {
			continue
		}
		if _, ok := body[name]; ok {
			body[name] = jsonNull
		}
	}
}

// givenString is the given key's value when it is a JSON string, else "".
func givenString(given map[string]json.RawMessage, key string) string {
	value, ok := given[key]
	if !ok {
		return ""
	}
	var s string
	if json.Unmarshal(value, &s) != nil {
		return ""
	}
	return s
}
