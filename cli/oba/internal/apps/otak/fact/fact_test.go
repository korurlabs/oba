package fact

import (
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"slices"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	versionID = "8a1d3c5e-2b4f-4e6a-9c7d-1f2e3a4b5c6d"
	factDoc   = `{"openapi":"3.1.0","components":{"schemas":{"FactCreateRequest":{"type":"object","required":["key"],` +
		`"properties":{"key":{"type":"string"},"visibility":{"type":"string","enum":["PUBLIC","INTERNAL"]}}}}}}`
)

func newAPI(t *testing.T) (*clitest.MockAPI, *client.Client) {
	t.Helper()
	api := clitest.NewMockAPI(t)
	return api, client.NewWithToken(api.URL(), clitest.OrgIDAcme, "tok")
}

func assertCalls(t *testing.T, api *clitest.MockAPI, want ...string) {
	t.Helper()
	if got := api.Calls(); !slices.Equal(got, want) {
		t.Errorf("calls = %q, want %q", got, want)
	}
}

func TestCheckKey(t *testing.T) {
	for _, key := range []string{"A", "7", "SAMPLE-KEY-A", "SAMPLE-2-B"} {
		if err := CheckKey(key); err != nil {
			t.Errorf("CheckKey(%q) = %v", key, err)
		}
	}
	for _, key := range []string{"", " ", ".", "..", "sample-key-a", "SAMPLE-key", "SAMPLE/KEY", "SAMPLE_KEY", "-SAMPLE", "SAMPLE-",
		"SAMPLE--KEY", " SAMPLE", "SAMPLE\n", "SAMPLE\nKEY", "SAMPLÉ"} {
		if err := CheckKey(key); err == nil {
			t.Errorf("CheckKey(%q) accepted a malformed key", key)
		}
	}
	if err := CheckKey("a\x1b[31mb"); err == nil || !strings.Contains(err.Error(), `"ab"`) {
		t.Errorf("err = %v, want the key without its escape sequence", err)
	}
}

func TestGetReadsTheChosenEndpoint(t *testing.T) {
	for _, tt := range []struct {
		public bool
		path   string
	}{
		{false, "GET /otak/facts/SAMPLE-KEY-A"},
		{true, "GET /otak/facts/SAMPLE-KEY-A/public"},
	} {
		api, c := newAPI(t)
		api.Respond(tt.path, http.StatusOK, `{"data":{"id":"`+versionID+`","key":"SAMPLE-KEY-A","versionNumber":2}}`)
		v, err := Get(c, "SAMPLE-KEY-A", tt.public)
		if err != nil || v.ID != versionID || v.VersionNumber != 2 {
			t.Errorf("public %t: version = %+v, err = %v", tt.public, v, err)
		}
		assertCalls(t, api, tt.path)
	}
}

func TestIsNoValidFact(t *testing.T) {
	for _, tt := range []struct {
		name string
		err  error
		want bool
	}{
		{"unknown key", &client.APIError{Status: 404, Code: "OTK_NOT_015"}, true},
		{"no valid version", &client.APIError{Status: 404, Code: "OTK_NOT_016"}, true},
		{"wrapped", fmt.Errorf("reading: %w", &client.APIError{Status: 404, Code: "OTK_NOT_016"}), true},
		{"unknown version id", &client.APIError{Status: 404, Code: "OTK_NOT_014"}, false},
		{"404 without a code", &client.APIError{Status: 404}, false},
		{"other status", &client.APIError{Status: 409, Code: "OTK_NOT_016"}, false},
		{"no API error", errors.New("OTK_NOT_015"), false},
		{"no error", nil, false},
	} {
		if got := IsNoValidFact(tt.err); got != tt.want {
			t.Errorf("%s: IsNoValidFact = %t, want %t", tt.name, got, tt.want)
		}
	}
}

func TestPropose(t *testing.T) {
	fields := []apidocs.Field{{Name: "key"}, {Name: "text"}}
	for _, tt := range []struct {
		name, body, wantErr string
		wantCalls           []string
	}{
		{"sends the body as given", `{"text":"Sample 1.50","key":"SAMPLE-KEY-A"}`, "", []string{"POST /otak/facts"}},
		{"refuses an unknown key", `{"key":"SAMPLE-KEY-A","txt":"Sample text"}`, `unknown field "txt"`, nil},
	} {
		t.Run(tt.name, func(t *testing.T) {
			api, c := newAPI(t)
			api.Respond("POST /otak/facts", http.StatusCreated, `{"data":{"id":"`+versionID+`","status":"PROPOSED"}}`)
			var obj map[string]json.RawMessage
			if err := json.Unmarshal([]byte(tt.body), &obj); err != nil {
				t.Fatal(err)
			}
			v, err := Propose(c, fields, json.RawMessage(tt.body), obj)
			assertCalls(t, api, tt.wantCalls...)
			if tt.wantErr != "" {
				if err == nil || !strings.Contains(err.Error(), tt.wantErr) {
					t.Errorf("err = %v, want %q", err, tt.wantErr)
				}
				return
			}
			if err != nil || v.ID != versionID {
				t.Errorf("version = %+v, err = %v", v, err)
			}
			if got := api.Request("POST /otak/facts").Body; got != tt.body {
				t.Errorf("body = %s, want %s", got, tt.body)
			}
		})
	}
}

func TestApprove(t *testing.T) {
	route := "POST /otak/facts/versions/" + versionID + "/approve"
	api, c := newAPI(t)
	api.Respond(route, http.StatusOK, `{"data":{"id":"`+versionID+`","status":"APPROVED"}}`)
	for _, id := range []string{"", "..", "SAMPLE-KEY-A", versionID + "/x"} {
		if _, err := Approve(c, id); err == nil || !strings.Contains(err.Error(), "invalid version ID") {
			t.Errorf("Approve(%q) = %v, want a refusal", id, err)
		}
	}
	assertCalls(t, api)
	v, err := Approve(c, " "+versionID+"\n")
	if err != nil || v.Status != "APPROVED" {
		t.Errorf("version = %+v, err = %v", v, err)
	}
	assertCalls(t, api, route)
	if body := api.Request(route).Body; body != "" {
		t.Errorf("body = %q, want none", body)
	}
}

// A write whose response cannot be read was still done, so the error says so and nobody repeats it.
func TestUnreadableResponseOfAWrite(t *testing.T) {
	api, c := newAPI(t)
	api.Respond("POST /otak/facts", http.StatusCreated, `no JSON`)
	api.Respond("POST /otak/facts/versions/"+versionID+"/approve", http.StatusOK, `no JSON`)
	if _, err := Propose(c, nil, json.RawMessage(`{}`), nil); err == nil || !strings.Contains(err.Error(), "the fact was proposed, but") {
		t.Errorf("Propose = %v", err)
	}
	if _, err := Approve(c, versionID); err == nil || !strings.Contains(err.Error(), "was approved, but") {
		t.Errorf("Approve = %v", err)
	}
}

func TestFieldSection(t *testing.T) {
	for _, tt := range []struct {
		name   string
		status int
		doc    string
		want   []string
	}{
		{"lists the fields", http.StatusOK, factDoc, []string{"Fields, from http", `"key": string,  (required)`, `"visibility": "PUBLIC" | "INTERNAL"`}},
		{"API without the schema", http.StatusOK, `{"openapi":"3.1.0","components":{"schemas":{"Other":{"type":"object"}}}}`, []string{"Fields unavailable: ", "FactCreateRequest"}},
		{"API down", http.StatusBadGateway, "", []string{"Fields unavailable: ", "/v3/api-docs"}},
	} {
		api, c := newAPI(t)
		api.Respond("GET /v3/api-docs", tt.status, tt.doc)
		got := FieldSection(c)
		for _, want := range tt.want {
			if !strings.Contains(got, want) {
				t.Errorf("%s: section lacks %q:\n%s", tt.name, want, got)
			}
		}
	}
}
