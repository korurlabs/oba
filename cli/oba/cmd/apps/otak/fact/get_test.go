package fact

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

func TestGetPrintsTheVersion(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+factPath, http.StatusOK, `{"data":`+versionJSON("APPROVED")+`}`)

	out, errOut, err := run(t, "", "get", "SAMPLE-KEY-A")
	if err != nil || out != block("APPROVED") || errOut != "" {
		t.Errorf("err = %v, stderr = %q, stdout =\n%s", err, errOut, out)
	}
	checkCalls(t, api, "GET "+factPath)
	if req := api.Request("GET " + factPath); req.Auth != storedToken || req.Org != clitest.OrgIDAcme {
		t.Errorf("Authorization %q, organization %q", req.Auth, req.Org)
	}
}

func TestGetPublicReadsThePublicFactWithoutASource(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+factPath+"/public", http.StatusOK,
		`{"data":{"id":"`+idVersion+`","key":"SAMPLE-KEY-A","versionNumber":2,"text":"Sample text","endDate":"2027-12-31","visibility":"PUBLIC","status":"APPROVED"}}`)

	out, _, err := run(t, "", "get", "SAMPLE-KEY-A", "--public")
	if err != nil || !strings.Contains(out, "Visibility  PUBLIC\n") || strings.Contains(out, "Source") {
		t.Errorf("err = %v, stdout =\n%s", err, out)
	}
	checkCalls(t, api, "GET "+factPath+"/public")
}

func TestGetJSONIsTheVersion(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+factPath, http.StatusOK, `{"data":`+versionJSON("APPROVED")+`}`)
	flush := captureJSON(t)

	if _, _, err := run(t, "", "get", "SAMPLE-KEY-A"); err != nil {
		t.Fatal(err)
	}
	if got := flush(); !strings.HasPrefix(got, "{\n  \"id\": \""+idVersion+`"`) || !strings.Contains(got, `"createdAt": "2026-12-01T09:00:00Z"`) {
		t.Errorf("json =\n%s", got)
	}
}

func TestGetExitCodes(t *testing.T) {
	for _, tt := range []struct {
		name, body, message string
		status, exit        int
	}{
		{"unknown key", missingJSON, "Error: OTK_NOT_015: Fact not found.\n", http.StatusNotFound, 5},
		{"no valid version", invalidJSON, "Error: OTK_NOT_016: The fact has no valid version.\n", http.StatusNotFound, 5},
		{"another 404", `{"error":{"code":"OTK_NOT_014","message":"Version not found."}}`, "OTK_NOT_014", http.StatusNotFound, 2},
		{"404 without a code", `not found`, "", http.StatusNotFound, 2},
		{"403", `{"error":{"code":"APP_SEC_001","message":"No access."}}`, "APP_SEC_001", http.StatusForbidden, 3},
		{"422", `{"error":{"code":"GEN_VAL_001","message":"Invalid key."}}`, "GEN_VAL_001", http.StatusUnprocessableEntity, 1},
		{"code of a missing version with another status", invalidJSON, "OTK_NOT_016", http.StatusConflict, 1},
	} {
		for _, public := range []bool{false, true} {
			name, path, args := tt.name, factPath, []string{"get", "SAMPLE-KEY-A"}
			if public {
				name, path, args = name+" public", path+"/public", append(args, "--public")
			}
			t.Run(name, func(t *testing.T) {
				api := newAPI(t)
				api.Respond("GET "+path, tt.status, tt.body)
				out, errOut, err := run(t, "", args...)
				checkFailure(t, out, errOut, err, tt.exit, tt.message)
				if tt.exit == 5 && errOut != tt.message {
					t.Errorf("stderr = %q, want %q", errOut, tt.message)
				}
			})
		}
	}
}

// With OBA_TOKEN, connecting reads /users/me; a malformed key is refused before that too.
func TestGetMalformedKeyMakesNoCall(t *testing.T) {
	for _, key := range []string{"", "sample-key-a", "..", "SAMPLE/KEY"} {
		t.Run(key, func(t *testing.T) {
			api := newAPI(t)
			t.Setenv("OBA_API_URL", api.URL())
			t.Setenv("OBA_TOKEN", "oat_sample")
			out, errOut, err := run(t, "", "get", key)
			checkFailure(t, out, errOut, err, 1, "invalid fact key")
			checkNoRequest(t, api)
		})
	}
}
