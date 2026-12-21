package domains

import (
	"encoding/json"
	"reflect"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

var current = client.EmailPolicy{AllowedDomains: []string{"fepatex.nl", "korur.com"}, GuestPolicy: client.GuestPolicyAnyDomain}

func TestMergeKeepsTheKeysLeftOut(t *testing.T) {
	tests := []struct {
		name  string
		given map[string]json.RawMessage
		want  client.EmailPolicy
	}{
		{"guest policy only", map[string]json.RawMessage{"guestPolicy": json.RawMessage(`"NO_GUESTS"`)},
			client.EmailPolicy{AllowedDomains: []string{"fepatex.nl", "korur.com"}, GuestPolicy: "NO_GUESTS"}},
		{"domains only, as given", map[string]json.RawMessage{"allowedDomains": json.RawMessage(`["Korur.com"]`)},
			client.EmailPolicy{AllowedDomains: []string{"Korur.com"}, GuestPolicy: "ANY_DOMAIN"}},
		{"empty list", map[string]json.RawMessage{"allowedDomains": json.RawMessage(`[]`)},
			client.EmailPolicy{AllowedDomains: []string{}, GuestPolicy: "ANY_DOMAIN"}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got, err := merge(current, tt.given)
			if err != nil {
				t.Fatal(err)
			}
			if !reflect.DeepEqual(got, tt.want) {
				t.Errorf("merged = %+v", got)
			}
		})
	}
	if current.GuestPolicy != "ANY_DOMAIN" || len(current.AllowedDomains) != 2 {
		t.Errorf("current changed: %+v", current)
	}
}

func TestMergeRefusals(t *testing.T) {
	for _, raw := range []string{`null`, `"korur.com"`, `["korur.com", 7]`, `[null]`} {
		if _, err := merge(current, map[string]json.RawMessage{"allowedDomains": json.RawMessage(raw)}); err == nil {
			t.Errorf("allowedDomains %s: no error", raw)
		}
	}
	for _, raw := range []string{`null`, `1`, `["NO_GUESTS"]`} {
		if _, err := merge(current, map[string]json.RawMessage{"guestPolicy": json.RawMessage(raw)}); err == nil {
			t.Errorf("guestPolicy %s: no error", raw)
		}
	}
}

func TestSame(t *testing.T) {
	if !same(current, client.EmailPolicy{AllowedDomains: []string{"korur.com", "fepatex.nl"}, GuestPolicy: "ANY_DOMAIN"}) {
		t.Error("the same domains in another order counted as a change")
	}
	if same(current, client.EmailPolicy{AllowedDomains: []string{"fepatex.nl", "korur.com", "korur.com"}, GuestPolicy: "ANY_DOMAIN"}) {
		t.Error("a repeated domain not counted")
	}
	if same(current, client.EmailPolicy{AllowedDomains: current.AllowedDomains, GuestPolicy: "NO_GUESTS"}) {
		t.Error("a different guest policy not counted")
	}
}
