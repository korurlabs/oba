package compliance

import (
	"encoding/json"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const storedJSON = `{"id":"` + idMFA + `","key":"KCTL-01","number":1,"name":"MFA enforced","description":"Why",` +
	`"expected":"Every account","weight":10,"category":"IDENTITY","outcome":"PASS","status":"DONE","version":3,` +
	`"updatedAt":"2026-11-25T10:00:00Z"}`

func updateFields() []apidocs.Field {
	names := []string{"name", "description", "expected", "weight", "category", "outcome", "status", "version"}
	fields := make([]apidocs.Field, len(names))
	for i, name := range names {
		fields[i] = apidocs.Field{Name: name}
	}
	return fields
}

func rawObject(t *testing.T, text string) map[string]json.RawMessage {
	t.Helper()
	var obj map[string]json.RawMessage
	if err := json.Unmarshal([]byte(text), &obj); err != nil {
		t.Fatal(err)
	}
	return obj
}

func mergedBody(t *testing.T, given string) string {
	t.Helper()
	body, err := mergeControlUpdate(rawObject(t, storedJSON), rawObject(t, given), updateFields())
	if err != nil {
		t.Fatal(err)
	}
	encoded, _ := json.Marshal(body)
	return string(encoded)
}

func TestMergeKeepsStoredFieldsSendsVersionAndNoStatus(t *testing.T) {
	got := mergedBody(t, `{"version":3,"weight":20}`)
	want := `{"category":"IDENTITY","description":"Why","expected":"Every account","name":"MFA enforced",` +
		`"outcome":"PASS","version":3,"weight":20}`
	if got != want {
		t.Errorf("body = %s", got)
	}
}

func TestMergeNullClearsDescriptionAndCategory(t *testing.T) {
	got := mergedBody(t, `{"version":3,"description":null,"category":null}`)
	if !strings.Contains(got, `"description":null`) || !strings.Contains(got, `"category":null`) {
		t.Errorf("body = %s", got)
	}
}

func TestMergeSendsStatusOnlyWhenItDiffers(t *testing.T) {
	if got := mergedBody(t, `{"version":3,"outcome":"FAIL","status":"DONE"}`); strings.Contains(got, `"status"`) {
		t.Errorf("unchanged status was sent: %s", got)
	}
	if got := mergedBody(t, `{"version":3,"status":"IN_PROGRESS"}`); !strings.Contains(got, `"status":"IN_PROGRESS"`) {
		t.Errorf("changed status was not sent: %s", got)
	}
}

func TestSplitReadOnlyKeepsIDAndKeyApart(t *testing.T) {
	rest, refs := splitReadOnly(rawObject(t, storedJSON), updateFields())
	for _, key := range []string{"id", "key", "number", "updatedAt"} {
		if _, ok := rest[key]; ok {
			t.Errorf("%s left in the request keys", key)
		}
	}
	if len(refs) != 2 || refs["id"] == nil || refs["key"] == nil {
		t.Errorf("refs = %v", refs)
	}
	if err := apidocs.CheckKeys(rest, updateFields()); err != nil {
		t.Errorf("printed control refused: %v", err)
	}
}

func TestSameControlRefusesAnotherControl(t *testing.T) {
	stored := rawObject(t, storedJSON)
	current := client.ComplianceControlDetail{ID: idMFA, Key: "KCTL-01"}
	if err := sameControl(current, stored, rawObject(t, `{"id":"`+idMFA+`","key":"kctl-01"}`)); err != nil {
		t.Errorf("same control refused: %v", err)
	}
	if err := sameControl(current, stored, rawObject(t, `{"key":"KCTL-02"}`)); err == nil ||
		!strings.Contains(err.Error(), "nothing was changed") {
		t.Errorf("err = %v", err)
	}
}

func TestChangesIgnoresVersionAndUnchangedValues(t *testing.T) {
	stored := rawObject(t, storedJSON)
	if controlChanges(stored, rawObject(t, `{"version":9,"weight":10,"description":"Why"}`)) {
		t.Error("unchanged values counted as a change")
	}
	if !controlChanges(stored, rawObject(t, `{"version":3,"weight":11}`)) {
		t.Error("a new weight was not a change")
	}
}

func TestIsVersion(t *testing.T) {
	for text, want := range map[string]bool{`0`: true, `3`: true, `-1`: false, `1.5`: false, `"3"`: false, `null`: false} {
		if got := isVersion(json.RawMessage(text)); got != want {
			t.Errorf("isVersion(%s) = %t", text, got)
		}
	}
}

func TestExplainStaleNamesControlAndStoredVersion(t *testing.T) {
	apiErr := client.ParseError(http.StatusConflict, []byte(`{"error":{"code":"KAZ_STA_031","message":"stale",`+
		`"errorValues":{"controlId":"`+idMFA+`","version":4}}}`))
	err := explainStale(apiErr, "KCTL-01")
	if err.Error() != "control KCTL-01 changed since you read it (now version 4), run get again" {
		t.Errorf("err = %v", err)
	}
	if client.ExitCode(err) != 1 || !isStale(err) {
		t.Errorf("exit %d stale %t", client.ExitCode(err), isStale(err))
	}
	other := &client.APIError{Status: http.StatusConflict, Code: "KAZ_STA_020", Message: "dup"}
	if got := explainStale(other, "KCTL-01"); got != other {
		t.Errorf("other error changed: %v", got)
	}
}
