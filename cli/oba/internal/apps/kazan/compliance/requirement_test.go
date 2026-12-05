package compliance

import (
	"errors"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestApplicabilityInputCheck(t *testing.T) {
	for name, tc := range map[string]struct {
		in   ApplicabilityInput
		want string
	}{
		"no requirement":        {ApplicabilityInput{Requirement: " ", Applicable: true}, "requirement is required"},
		"exclusion without why": {ApplicabilityInput{Requirement: "A.7.5", Justification: "  "}, "--justification is required"},
		"too long":              {ApplicabilityInput{Requirement: "A.7.5", Justification: strings.Repeat("x", 2001)}, "at most 2000"},
		"inclusion":             {ApplicabilityInput{Requirement: "A.7.5", Applicable: true}, ""},
		"exclusion":             {ApplicabilityInput{Requirement: "A.7.5", Justification: "No premises"}, ""},
	} {
		t.Run(name, func(t *testing.T) {
			err := tc.in.Check()
			if (tc.want == "") != (err == nil) || (err != nil && !strings.Contains(err.Error(), tc.want)) {
				t.Errorf("err = %v, want %q", err, tc.want)
			}
		})
	}
}

const (
	idISO   = "a0000000-0000-4000-8000-000000000001"
	idOther = "a0000000-0000-4000-8000-000000000002"
)

// twoFrameworks holds A.8.1 in ISO and in another framework, so the bare code is ambiguous.
var twoFrameworks = []client.ComplianceRequirement{
	{ID: idISO, Key: "ISO27001:2022/A.8.1", FrameworkKey: "ISO27001:2022", Code: "A.8.1"},
	{ID: idOther, Key: "OTHER/A.8.1", FrameworkKey: "OTHER", Code: "A.8.1"},
	{ID: "a0000000-0000-4000-8000-000000000003", Key: "ISO27001:2022/A.8.13", FrameworkKey: "ISO27001:2022", Code: "A.8.13"},
}

func TestMatchRequirementByCodeIsExact(t *testing.T) {
	r, err := matchRequirement(testRequirements, "a.8.1")
	if err != nil || r.ID != "r2" {
		t.Fatalf("r %+v err %v", r, err)
	}
	var apiErr *client.APIError
	if _, err := matchRequirement(testRequirements, "A.8"); !errors.As(err, &apiErr) ||
		apiErr.Code != client.CodeComplianceRequirementNotFound || apiErr.Status != 404 {
		t.Errorf("prefix: err = %v", err)
	}
}

func TestMatchRequirementAmbiguousCodeListsIDs(t *testing.T) {
	_, err := matchRequirement(twoFrameworks, "A.8.1")
	want := "2 requirements have code A.8.1, so it is ambiguous; pass the id, the key or --framework instead:\n" +
		"  " + idISO + "  ISO27001:2022/A.8.1\n" +
		"  " + idOther + "  OTHER/A.8.1"
	if err == nil || err.Error() != want {
		t.Errorf("err = %v", err)
	}
}

func TestMatchRequirementByIDAndKey(t *testing.T) {
	r, err := matchRequirement(twoFrameworks, strings.ToUpper(idOther))
	if err != nil || r.Key != "OTHER/A.8.1" {
		t.Errorf("by id: r %+v err %v", r, err)
	}
	r, err = matchRequirement(twoFrameworks, "iso27001:2022/a.8.1")
	if err != nil || r.ID != idISO {
		t.Errorf("by key: r %+v err %v", r, err)
	}
	var apiErr *client.APIError
	if _, err := matchRequirement(twoFrameworks, "ISO27001:2022/A.8"); !errors.As(err, &apiErr) || apiErr.Status != 404 {
		t.Errorf("key prefix: err = %v", err)
	}
	if _, err := matchRequirement(twoFrameworks, "a0000000-0000-4000-8000-000000000009"); !errors.As(err, &apiErr) || apiErr.Status != 404 {
		t.Errorf("unknown id: err = %v", err)
	}
}
