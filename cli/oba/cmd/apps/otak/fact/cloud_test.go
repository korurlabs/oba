package fact

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const ignoredWarning = "OBA_TOKEN is ignored in a cloud run"

// newCloudAPI is newAPI for a cloud run: OBA_API_URL points at the mock and /users/me answers for
// the agent in Acme. A stored session, signed in to Beta, and OBA_TOKEN are present too, so a call
// that used either one would show.
func newCloudAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	api := newAPI(t)
	t.Setenv("CLAUDE_CODE_REMOTE", "true")
	api.Respond("GET /users/me", http.StatusOK, clitest.UserMeJSON)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDBeta)
	t.Setenv("OBA_API_URL", api.URL())
	t.Setenv("OBA_TOKEN", "oat_must_not_be_sent")
	return api
}

// checkUnsigned fails the test when no request was made, when one carried a credential, or when a
// facts call went to another organization than the agent's.
func checkUnsigned(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	if len(api.Requests()) == 0 {
		t.Error("no request was made")
	}
	for _, req := range api.Requests() {
		if req.Auth != "" {
			t.Errorf("%s %s carried Authorization %q", req.Method, req.Path, req.Auth)
		}
		if strings.HasPrefix(req.Path, "/otak/facts") && req.Org != clitest.OrgIDAcme {
			t.Errorf("%s %s went to organization %q, want the agent's %q", req.Method, req.Path, req.Org, clitest.OrgIDAcme)
		}
	}
}

func TestCloudGetSendsNoCredential(t *testing.T) {
	api := newCloudAPI(t)
	api.Respond("GET "+factPath, http.StatusOK, `{"data":`+versionJSON("APPROVED")+`}`)
	out, errOut, err := run(t, "", "get", "SAMPLE-KEY-A")
	if err != nil || out != block("APPROVED") || !strings.Contains(errOut, ignoredWarning) {
		t.Errorf("err = %v, stderr = %q, stdout =\n%s", err, errOut, out)
	}
	checkCalls(t, api, "GET /users/me", "GET "+factPath)
	checkUnsigned(t, api)
}

func TestCloudGetMissingFactExits5(t *testing.T) {
	api := newCloudAPI(t)
	api.Respond("GET "+factPath, http.StatusNotFound, missingJSON)
	out, errOut, err := run(t, "", "get", "SAMPLE-KEY-A")
	checkFailure(t, out, errOut, err, 5, "Error: OTK_NOT_015: Fact not found.\n")
	checkUnsigned(t, api)
}

func TestCloudProposeSendsNoCredential(t *testing.T) {
	api := newCloudAPI(t)
	api.Respond(proposeRoute, http.StatusCreated, `{"data":`+versionJSON("PROPOSED")+`}`)
	out, errOut, err := run(t, proposalJSON, "propose")
	if err != nil || !strings.HasPrefix(out, "Proposed fact SAMPLE-KEY-A version 2\n") || !strings.Contains(errOut, ignoredWarning) {
		t.Errorf("err = %v, stderr = %q, stdout =\n%s", err, errOut, out)
	}
	checkCalls(t, api, "GET /users/me", proposeRoute)
	checkUnsigned(t, api)
}

func TestCloudProposeHelpListsTheFields(t *testing.T) {
	api := newCloudAPI(t)
	out, _, err := run(t, "", "propose", "--help")
	if err != nil || !strings.Contains(out, `"ownerUserId": string`) {
		t.Errorf("err = %v, stdout =\n%s", err, out)
	}
	checkUnsigned(t, api)
}

// Only a signed-in person lists and approves, so a cloud run is refused before any call, also with
// a malformed id and whether or not a token is present.
func TestCloudListAndApproveAreRefused(t *testing.T) {
	const approval = "approving a fact works only for a signed-in person, not in a cloud run; ask a person to run 'oba otak fact approve <versionId>'"
	const listing = "listing facts works only for a signed-in person, not in a cloud run; read one fact with 'oba otak fact get <key>'"
	for _, tt := range []struct {
		name, want string
		args       []string
	}{
		{"list", listing, []string{"list"}},
		{"list with a filter", listing, []string{"list", "--status", "proposed"}},
		{"list with an unknown status", listing, []string{"list", "--status", "rejected"}},
		{"list with days out of range", listing, []string{"list", "--ends-within-days", "366"}},
		{"approve", approval, []string{"approve", idVersion}},
		{"approve a malformed id", approval, []string{"approve", "SAMPLE-KEY-A"}},
	} {
		for _, token := range []string{"", "oat_must_not_be_sent"} {
			t.Run(tt.name+" token "+token, func(t *testing.T) {
				api := newCloudAPI(t)
				t.Setenv("OBA_TOKEN", token)
				out, errOut, err := run(t, "", tt.args...)
				checkFailure(t, out, errOut, err, 3, tt.want)
				if err != nil && err.Error() != tt.want {
					t.Errorf("err = %q, want %q", err, tt.want)
				}
				checkNoRequest(t, api)
			})
		}
	}
}
