package agentrun

import (
	"errors"
	"fmt"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const (
	changeVersionID   = "bbbbbbbb-cccc-dddd-eeee-ffffffffffff"
	changeSubmittedAt = "2026-12-21T09:15:00.123456Z"
)

// TestChangeDecisionCheck checks that Check takes what the API takes and refuses, in the order
// version, submit time, event, comment, what it would refuse; the submit time is an RFC 3339 time
// with or without fractions of a second, and the comment limit counts UTF-16 code units, so an
// emoji counts twice.
func TestChangeDecisionCheck(t *testing.T) {
	cases := map[string]struct {
		request ChangeDecisionRequest
		want    string
	}{
		"approve without comment":  {ChangeDecisionRequest{changeVersionID, changeSubmittedAt, "APPROVE", ""}, ""},
		"reject with comment":      {ChangeDecisionRequest{changeVersionID, changeSubmittedAt, "REJECT", "Too broad."}, ""},
		"comment at the limit":     {ChangeDecisionRequest{changeVersionID, changeSubmittedAt, "REJECT", strings.Repeat("😀", 1_000)}, ""},
		"version":                  {ChangeDecisionRequest{"v7", changeSubmittedAt, "APPROVE", ""}, "--version must be"},
		"bad version before event": {ChangeDecisionRequest{"", "", "COMMENT", ""}, "--version must be"},
		"whole seconds":            {ChangeDecisionRequest{changeVersionID, "2026-12-21T09:15:00Z", "APPROVE", ""}, ""},
		"offset time":              {ChangeDecisionRequest{changeVersionID, "2026-12-21T10:15:00.5+01:00", "APPROVE", ""}, ""},
		"no submit time":           {ChangeDecisionRequest{changeVersionID, "", "APPROVE", ""}, "--submitted-at must be"},
		"submit time without zone": {ChangeDecisionRequest{changeVersionID, "2026-12-21T09:15:00", "APPROVE", ""}, "--submitted-at must be"},
		"submit time before event": {ChangeDecisionRequest{changeVersionID, "yesterday", "COMMENT", ""}, "--submitted-at must be"},
		"comment event":            {ChangeDecisionRequest{changeVersionID, changeSubmittedAt, "COMMENT", "Hm."}, "--event must be one of APPROVE, REJECT"},
		"reject without comment":   {ChangeDecisionRequest{changeVersionID, changeSubmittedAt, "REJECT", ""}, "--body-file must hold a comment for REJECT"},
		"reject blank comment":     {ChangeDecisionRequest{changeVersionID, changeSubmittedAt, "REJECT", " \n"}, "--body-file must hold a comment for REJECT"},
		"comment over the limit": {ChangeDecisionRequest{changeVersionID, changeSubmittedAt, "APPROVE", strings.Repeat("😀", 1_000) + "a"},
			"the comment has 2001 UTF-16 code units; the API takes at most 2000"},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			err := tc.request.Check()
			if tc.want == "" {
				if err != nil {
					t.Fatalf("refused: %v", err)
				}
				return
			}
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Fatalf("got %v, want %q", err, tc.want)
			}
		})
	}
}

// TestIsChangeConflict checks that only a 409 with a config code stops the review: another 409
// or a config code on another status says nothing about whether the version takes the decision.
func TestIsChangeConflict(t *testing.T) {
	cases := map[string]struct {
		err  error
		want bool
	}{
		"409 config code":  {&client.APIError{Status: http.StatusConflict, Code: "KAY_CFG_017"}, true},
		"wrapped":          {fmt.Errorf("decide: %w", &client.APIError{Status: http.StatusConflict, Code: "KAY_CFG_002"}), true},
		"409 plan code":    {&client.APIError{Status: http.StatusConflict, Code: "KAY_PLN_005"}, false},
		"403 config code":  {&client.APIError{Status: http.StatusForbidden, Code: "KAY_CFG_004"}, false},
		"not an API error": {errors.New("connection refused"), false},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			if got := IsChangeConflict(tc.err); got != tc.want {
				t.Errorf("IsChangeConflict = %v, want %v", got, tc.want)
			}
		})
	}
}
