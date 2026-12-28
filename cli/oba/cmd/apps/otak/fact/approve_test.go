package fact

import (
	"net/http"
	"testing"
)

func TestApproveApprovesExactlyThatVersion(t *testing.T) {
	for _, arg := range []string{idVersion, " " + idVersion + "\n"} {
		api := newAPI(t)
		api.Respond("POST "+approvePath, http.StatusOK, `{"data":`+versionJSON("APPROVED")+`}`)
		out, _, err := run(t, "", "approve", arg)
		if err != nil || out != "Approved fact SAMPLE-KEY-A version 2\n"+block("APPROVED") {
			t.Errorf("approve %q: err = %v, stdout =\n%s", arg, err, out)
		}
		checkCalls(t, api, "POST "+approvePath)
		if body := api.Request("POST " + approvePath).Body; body != "" {
			t.Errorf("body = %q, want none", body)
		}
	}
}

// With OBA_TOKEN, connecting reads /users/me; a malformed id is refused before that too.
func TestApproveMalformedIDMakesNoCall(t *testing.T) {
	for _, token := range []string{"", "oat_sample"} {
		for _, id := range []string{"", "..", "SAMPLE-KEY-A", idVersion + "/x"} {
			api := newAPI(t)
			t.Setenv("OBA_API_URL", api.URL())
			t.Setenv("OBA_TOKEN", token)
			out, errOut, err := run(t, "", "approve", id)
			checkFailure(t, out, errOut, err, 1, "invalid version ID")
			checkNoRequest(t, api)
		}
	}
}

func TestApproveRefusedByTheAPI(t *testing.T) {
	for _, tt := range []struct {
		name, body, code string
		status, exit     int
	}{
		{"unknown version", `{"error":{"code":"OTK_NOT_014","message":"Version not found."}}`, "OTK_NOT_014", http.StatusNotFound, 2},
		{"not proposed", `{"error":{"code":"OTK_STA_017","message":"The version is not proposed."}}`, "OTK_STA_017", http.StatusConflict, 1},
		{"plain member", refusedJSON, "ORG_SEC_003", http.StatusForbidden, 3},
		{"agent token", agentJSON, "AGT_SEC_002", http.StatusForbidden, 3},
	} {
		t.Run(tt.name, func(t *testing.T) {
			api := newAPI(t)
			api.Respond("POST "+approvePath, tt.status, tt.body)
			out, errOut, err := run(t, "", "approve", idVersion)
			checkFailure(t, out, errOut, err, tt.exit, tt.code)
		})
	}
}
