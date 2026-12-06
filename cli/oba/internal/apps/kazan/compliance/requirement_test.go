package compliance

import (
	"errors"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestCheckRequirementRef(t *testing.T) {
	if err := CheckRequirementRef(" "); !errors.Is(err, errNoRequirement) {
		t.Errorf("blank: err = %v", err)
	}
	if err := CheckRequirementRef("A.7.5"); err != nil {
		t.Errorf("A.7.5: err = %v", err)
	}
}

func TestJustificationLabel(t *testing.T) {
	if got := JustificationLabel(true); got != "Reason for inclusion" {
		t.Errorf("applicable: %q", got)
	}
	if got := JustificationLabel(false); got != "Justification" {
		t.Errorf("not applicable: %q", got)
	}
}

const (
	idISO   = "a0000000-0000-4000-8000-000000000001"
	idOther = "a0000000-0000-4000-8000-000000000002"
)

// twoFrameworks holds A.8.1 in ISO and in another framework, so the bare code is ambiguous.
var twoFrameworks = []client.ComplianceRequirementListItem{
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
