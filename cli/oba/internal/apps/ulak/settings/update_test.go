package settings

import (
	"encoding/json"
	"reflect"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

var stored = []client.KeyPrefix{{Kind: "CONTROL", Prefix: "KCTL"}, {Kind: "POLICY", Prefix: "KPOL"}, {Kind: "VULNERABILITY", Prefix: "KVE"}}

func TestGivenPrefixesKeepTheAPIOrderAndTheValueAsGiven(t *testing.T) {
	got, err := givenPrefixes(stored, map[string]json.RawMessage{"VULNERABILITY": json.RawMessage(`"kse"`), "CONTROL": json.RawMessage(` "KCTL" `)})
	if err != nil {
		t.Fatal(err)
	}
	want := []client.KeyPrefix{{Kind: "CONTROL", Prefix: "KCTL"}, {Kind: "VULNERABILITY", Prefix: "kse"}}
	if !reflect.DeepEqual(got, want) {
		t.Errorf("prefixes = %+v", got)
	}
}

func TestGivenPrefixesRefusals(t *testing.T) {
	tests := []struct {
		name  string
		given map[string]json.RawMessage
		want  string
	}{
		{"kind in lower case", map[string]json.RawMessage{"policy": json.RawMessage(`"KPOL"`)}, `unknown kind "policy". Did you mean "POLICY"?`},
		{"kind far from any", map[string]json.RawMessage{"SUPPLIER": json.RawMessage(`"KSUP"`)}, `unknown kind "SUPPLIER"; kinds: CONTROL, POLICY, VULNERABILITY`},
		{"prefix a number", map[string]json.RawMessage{"POLICY": json.RawMessage(`7`)}, `the prefix of POLICY must be a JSON string, such as "KPOL"`},
		{"prefix null", map[string]json.RawMessage{"POLICY": json.RawMessage(`null`)}, `the prefix of POLICY must be a JSON string, such as "KPOL"`},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if _, err := givenPrefixes(stored, tt.given); err == nil || err.Error() != tt.want {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
		})
	}
}

func TestChanges(t *testing.T) {
	if changes(stored, []client.KeyPrefix{{Kind: "POLICY", Prefix: "KPOL"}}) {
		t.Error("an equal prefix counted as a change")
	}
	if !changes(stored, []client.KeyPrefix{{Kind: "CONTROL", Prefix: "KCTL"}, {Kind: "POLICY", Prefix: "POL"}}) {
		t.Error("a different prefix not counted")
	}
}
