package compliance

import (
	"encoding/json"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
)

func raw(s string) json.RawMessage { return json.RawMessage(s) }

func TestMergeUpdateLaysGivenKeysOverStoredValues(t *testing.T) {
	fields := []apidocs.Field{{Name: "name"}, {Name: "weight"}, {Name: "description"}}
	stored := map[string]json.RawMessage{"name": raw(`"MFA"`), "weight": raw(`10`), "description": raw(`"Why"`), "id": raw(`"x"`)}
	given := map[string]json.RawMessage{"weight": raw(`20`), "description": raw(`null`)}
	body, err := mergeUpdate("control", stored, given, fields)
	if err != nil {
		t.Fatal(err)
	}
	out, _ := json.Marshal(body)
	if string(out) != `{"description":null,"name":"MFA","weight":20}` {
		t.Errorf("body = %s", out)
	}
}

func TestMergeUpdateRefusesAFieldTheRecordLacks(t *testing.T) {
	fields := []apidocs.Field{{Name: "name"}, {Name: "location"}}
	_, err := mergeUpdate("asset", map[string]json.RawMessage{"name": raw(`"A"`)}, map[string]json.RawMessage{}, fields)
	if err == nil || !strings.Contains(err.Error(), `cannot keep field "location": the asset as read has no such field`) {
		t.Errorf("err = %v", err)
	}
}

func TestChangesComparesDecodedJSON(t *testing.T) {
	stored := map[string]json.RawMessage{"weight": raw(`10`), "ids": raw(`["a","b"]`)}
	if changes(stored, map[string]json.RawMessage{"weight": raw(` 10.0 `), "ids": raw(`[ "a", "b" ]`)}, nil) {
		t.Error("equal values counted as a change")
	}
	if !changes(stored, map[string]json.RawMessage{"ids": raw(`["b","a"]`)}, nil) {
		t.Error("a new order of a plain list is a change")
	}
	if changes(stored, map[string]json.RawMessage{"ids": raw(`["B","a","a"]`)}, []string{"ids"}) {
		t.Error("a link set in another order counted as a change")
	}
	if !changes(stored, map[string]json.RawMessage{"name": raw(`"x"`)}, nil) {
		t.Error("a key the record lacks is a change")
	}
	if changes(stored, map[string]json.RawMessage{"version": raw(`4`)}, nil) {
		t.Error("the version alone counted as a change")
	}
}

func TestClearUnlessGiven(t *testing.T) {
	body := map[string]json.RawMessage{"approvedOn": raw(`"2026-11-18"`), "approvedBy": raw(`"CISO"`)}
	clearUnlessGiven(body, map[string]json.RawMessage{"approvedBy": raw(`"CEO"`)}, "approvedOn", "approvedBy", "absent")
	out, _ := json.Marshal(body)
	if string(out) != `{"approvedBy":"CISO","approvedOn":null}` {
		t.Errorf("body = %s", out)
	}
}
