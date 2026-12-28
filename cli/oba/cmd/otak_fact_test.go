package cmd

import (
	"bytes"
	"encoding/json"
	"errors"
	"net/http"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
)

// The extra field is one the CLI does not know, so the test sees that --json keeps the API's data.
const otakFactJSON = `{"id":"8a1d3c5e-2b4f-4e6a-9c7d-1f2e3a4b5c6d","key":"SAMPLE-KEY-A","versionNumber":2,` +
	`"text":"Sample text","source":"Sample source","endDate":"2027-12-31","visibility":"INTERNAL","status":"APPROVED",` +
	`"createdAt":"2026-12-01T09:00:00Z","extra":1.10}`

func TestJSONOtakFactGetIsTheData(t *testing.T) {
	api := signedIn(t)
	api.Respond("GET /otak/facts/SAMPLE-KEY-A", http.StatusOK, `{"data":`+otakFactJSON+`}`)

	out, _, err := run(t, "otak", "fact", "get", "SAMPLE-KEY-A", "--json")
	if err != nil {
		t.Fatal(err)
	}
	var got bytes.Buffer
	if err := json.Compact(&got, []byte(out)); err != nil {
		t.Fatalf("stdout is not JSON: %v\n%s", err, out)
	}
	if got.String() != otakFactJSON {
		t.Errorf("out = %s, want %s", got.String(), otakFactJSON)
	}
}

func TestJSONOtakFactGetMissingExitsFiveWithoutOutput(t *testing.T) {
	api := signedIn(t)
	api.Respond("GET /otak/facts/SAMPLE-KEY-A", http.StatusNotFound, `{"error":{"code":"OTK_NOT_015","message":"Fact not found."}}`)

	out, errOut, err := run(t, "otak", "fact", "get", "SAMPLE-KEY-A", "--json")
	var exitErr *exitcode.Error
	if !errors.As(err, &exitErr) || exitErr.Code != 5 {
		t.Errorf("err = %v, want an exitcode.Error with 5", err)
	}
	if out != "" {
		t.Errorf("stdout = %q, want none", out)
	}
	if want := "Error: OTK_NOT_015: Fact not found.\n"; errOut != want {
		t.Errorf("stderr = %q, want %q", errOut, want)
	}
}
