package settings

import (
	"encoding/json"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
)

var kazan = App{Name: "kazan", Path: "/kazan/vulnerability-settings", UpdateSchema: "VulnerabilitySettingUpdateRequest"}

func TestMergeUpdateLaysGivenKeysOverCurrent(t *testing.T) {
	current := map[string]json.RawMessage{"vulnerabilityKeyPrefix": json.RawMessage(`"KVE"`), "other": json.RawMessage(`1`)}
	fields := []apidocs.Field{{Name: "vulnerabilityKeyPrefix"}, {Name: "other"}}
	body, err := mergeUpdate(kazan, current, map[string]json.RawMessage{"vulnerabilityKeyPrefix": json.RawMessage(`"KSE"`)}, fields)
	if err != nil {
		t.Fatal(err)
	}
	if string(body["vulnerabilityKeyPrefix"]) != `"KSE"` || string(body["other"]) != "1" || len(body) != 2 {
		t.Errorf("body = %v", body)
	}
}

func TestMergeUpdateRefusesFieldTheSettingsLack(t *testing.T) {
	_, err := mergeUpdate(kazan, map[string]json.RawMessage{}, map[string]json.RawMessage{}, []apidocs.Field{{Name: "vulnerabilityKeyPrefix"}})
	if err == nil || !strings.Contains(err.Error(), `cannot keep field "vulnerabilityKeyPrefix": the kazan settings`) {
		t.Fatalf("err = %v", err)
	}
}

func TestChangesComparesDecodedJSON(t *testing.T) {
	current := map[string]json.RawMessage{"vulnerabilityKeyPrefix": json.RawMessage(`"KVE"`)}
	if changes(current, map[string]json.RawMessage{"vulnerabilityKeyPrefix": json.RawMessage(` "KVE" `)}) {
		t.Error("equal values counted as a change")
	}
	if !changes(current, map[string]json.RawMessage{"vulnerabilityKeyPrefix": json.RawMessage(`"KSE"`)}) {
		t.Error("different value not counted")
	}
}
