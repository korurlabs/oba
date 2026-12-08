package compliance

import (
	"net/http"
	"strings"
	"testing"
)

func TestFrameworkList(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+frameworksURL, http.StatusOK, frameworksJSON)
	out, _, err := runCLI(t, "", "kazan", "compliance", "framework", "list")
	if err != nil {
		t.Fatal(err)
	}
	want := "KEY            NAME           VERSION  READINESS  APPLICABLE  IMPLEMENTED  PARTIALLY  NOT IMPLEMENTED\n" +
		"ISO27001:2022  ISO/IEC 27001  2022     50%        90/93       40           10         40\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
}

func TestFrameworkListNoApplicableShowsDash(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+frameworksURL, http.StatusOK,
		`{"data":[{"id":"f1","key":"ISO27001:2022","name":"ISO/IEC 27001","version":"2022","publisher":"ISO/IEC","readiness":{}}]}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "framework", "list")
	if err != nil || !strings.Contains(out, "2022     -          0/0") {
		t.Errorf("out %q err %v", out, err)
	}
}
