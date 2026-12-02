package comment

import (
	"net/http"
	"net/http/httptest"
	"strconv"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const storedToken = "Bearer access-token"

// newCloudAPI is newAPI for a cloud run: OBA_API_URL points at the mock and /users/me answers for
// the agent in Acme. The laptop's stored session, signed in to Beta, and OBA_TOKEN are present
// too, so a call that used either one would show.
func newCloudAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, false)
	t.Setenv("CLAUDE_CODE_REMOTE", "true")
	api := clitest.NewMockAPI(t)
	api.Respond("GET /users/me", http.StatusOK, clitest.UserMeJSON)
	api.Respond("GET /kazan/boards", http.StatusOK, treeJSON)
	api.Respond("GET /kazan/tickets/by-key/OPS-12", http.StatusOK, ticketJSON)
	api.Respond("GET "+commentsPath, http.StatusOK, commentsJSON)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDBeta)
	t.Setenv("OBA_API_URL", api.URL())
	t.Setenv("OBA_TOKEN", "oat_must_not_be_sent")
	return api
}

// checkUnsigned fails the test when a request carried a credential or a comment call went to
// another organization than the agent's.
func checkUnsigned(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	for _, req := range api.Requests() {
		if req.Auth != "" {
			t.Errorf("%s %s carried Authorization %q", req.Method, req.Path, req.Auth)
		}
		if req.Path == commentsPath && req.Org != clitest.OrgIDAcme {
			t.Errorf("%s %s went to organization %q, want the agent's %q", req.Method, req.Path, req.Org, clitest.OrgIDAcme)
		}
	}
}

// In a cloud run the VM holds no credential: the proxy adds the agent token, so neither the
// stored session nor OBA_TOKEN may sign a comment.
func TestCloudCommentAddSendsNoCredential(t *testing.T) {
	api := newCloudAPI(t)
	api.Respond("POST "+commentsPath, http.StatusCreated, `{"data":{"id":"new1","content":"Done"}}`)

	out, errOut, err := run(t, "", "add", "OPS-12", "--content", "Done")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Added comment new1\n" || !strings.Contains(errOut, "OBA_TOKEN is ignored in a cloud run") {
		t.Errorf("stdout %q, stderr %q", out, errOut)
	}
	if body := api.Request("POST " + commentsPath).Body; body != `{"content":"Done"}` {
		t.Errorf("body %s", body)
	}
	want := "GET /users/me,GET /kazan/boards,GET /kazan/tickets/by-key/OPS-12,POST " + commentsPath
	if got := strings.Join(api.Calls(), ","); got != want {
		t.Errorf("calls = %s", got)
	}
	checkUnsigned(t, api)
}

// TestCloudCommentListJSONIsTheCommentsWithoutACredential checks that list --json in a cloud run
// prints the comments only, not the ticket or the agent's user, and signs no call with a credential.
func TestCloudCommentListJSONIsTheCommentsWithoutACredential(t *testing.T) {
	api := newCloudAPI(t)
	flush := captureJSON(t)

	if _, _, err := run(t, "", "list", "OPS-12"); err != nil {
		t.Fatal(err)
	}
	got := flush()
	if !strings.Contains(got, `"authorFirstName": "Ada"`) || strings.Contains(got, `"key": "OPS-12"`) ||
		strings.Contains(got, `"defaultOrganizationId"`) {
		t.Errorf("json =\n%s", got)
	}
	checkUnsigned(t, api)
}

// On a laptop list and add sign in as before: the stored session's token and organization, and
// no lookup of /users/me.
func TestLaptopCommentAddSignsWithTheStoredSession(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+commentsPath, http.StatusCreated, `{"data":{"id":"new1","content":"Done"}}`)

	out, _, err := run(t, "", "add", "OPS-12", "--content", "Done")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Added comment new1\n" {
		t.Errorf("stdout %q", out)
	}
	want := "GET /kazan/boards,GET /kazan/tickets/by-key/OPS-12,POST " + commentsPath
	if got := strings.Join(api.Calls(), ","); got != want {
		t.Errorf("calls = %s", got)
	}
	for _, req := range api.Requests() {
		if req.Auth != storedToken || req.Org != clitest.OrgIDAcme {
			t.Errorf("%s %s: Authorization %q, organization %q", req.Method, req.Path, req.Auth, req.Org)
		}
	}
}

// A refusal of a cloud comment call exits as on a laptop: 3 for a 403, 2 for a 404, 1 otherwise;
// a 401 names the network secret, the only credential a cloud run has.
func TestCloudCommentRefusalKeepsItsExitCode(t *testing.T) {
	for _, tc := range []struct {
		name, route, body string
		args              []string
		status, exit      int
		message           string
	}{
		{"add 403", "POST " + commentsPath, `{"error":{"code":"KAZ_SEC_002","message":"User does not have sufficient board permissions."}}`,
			[]string{"add", "OPS-12", "--content", "Done"}, http.StatusForbidden, 3, "KAZ_SEC_002: User does not have sufficient board permissions."},
		{"add 404", "POST " + commentsPath, `{"error":{"code":"KAZ_NOT_002","message":"Board member not found."}}`,
			[]string{"add", "OPS-12", "--content", "Done"}, http.StatusNotFound, 2, "KAZ_NOT_002: Board member not found."},
		{"list 404", "GET " + commentsPath, `{"error":{"code":"KAZ_NOT_004","message":"Ticket not found."}}`,
			[]string{"list", "OPS-12"}, http.StatusNotFound, 2, "KAZ_NOT_004: Ticket not found."},
		{"list 401", "GET " + commentsPath, `{"error":{"code":"AGT_SEC_001","message":"Invalid token"}}`,
			[]string{"list", "OPS-12"}, http.StatusUnauthorized, 1, "refused the network secret of this cloud environment for 127.0.0.1"},
	} {
		t.Run(tc.name, func(t *testing.T) {
			api := newCloudAPI(t)
			api.Respond(tc.route, tc.status, tc.body)

			_, _, err := run(t, "", tc.args...)
			if err == nil || !strings.Contains(err.Error(), tc.message) {
				t.Fatalf("err = %v, want it to contain %q", err, tc.message)
			}
			if code := client.ExitCode(err); code != tc.exit {
				t.Errorf("exit %d, want %d", code, tc.exit)
			}
			checkUnsigned(t, api)
		})
	}
}

// The proxy adds the network secret by host, and a followed redirect would carry the comment and
// the organization header to another place. A cloud run follows none: the 3xx answer itself is
// the refusal.
func TestCloudCommentFollowsNoRedirect(t *testing.T) {
	var elsewhere atomic.Int32
	target := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		elsewhere.Add(1)
		clitest.WriteJSON(w, `{"data":{"id":"new1","content":"Done"}}`)
	}))
	t.Cleanup(target.Close)

	for _, status := range []int{http.StatusMovedPermanently, http.StatusFound, http.StatusSeeOther,
		http.StatusTemporaryRedirect, http.StatusPermanentRedirect} {
		t.Run(strconv.Itoa(status), func(t *testing.T) {
			api := newCloudAPI(t)
			redirect := func(w http.ResponseWriter, r *http.Request) {
				http.Redirect(w, r, target.URL+r.URL.Path, status)
			}
			api.Handle("POST "+commentsPath, redirect)
			api.Handle("GET "+commentsPath, redirect)

			for _, args := range [][]string{{"add", "OPS-12", "--content", "Done"}, {"list", "OPS-12"}} {
				out, _, err := run(t, "", args...)
				if err == nil {
					t.Fatalf("%s answered with %d was accepted:\n%s", args[0], status, out)
				}
				if code := client.ExitCode(err); code != 1 {
					t.Errorf("%s: exit %d (%v), want 1", args[0], code, err)
				}
			}
		})
	}
	if n := elsewhere.Load(); n != 0 {
		t.Errorf("the redirect target received %d requests, want none", n)
	}
}

// Changing and deleting a comment keep the person's sign-in: a cloud session without one is
// refused before any call.
func TestCloudCommentUpdateAndDeleteNeedASignIn(t *testing.T) {
	clitest.SetupHome(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, false)
	t.Setenv("CLAUDE_CODE_REMOTE", "true")
	api := clitest.NewMockAPI(t)
	t.Setenv("OBA_API_URL", api.URL())

	for _, args := range [][]string{
		{"update", "OPS-12", "--comment-id", idComment, "--content", "Changed"},
		{"delete", "OPS-12", "--comment-id", idComment},
	} {
		_, _, err := run(t, "", args...)
		if err == nil || !strings.Contains(err.Error(), "You are not logged in. Run 'oba login'.") {
			t.Errorf("%s: err = %v", args[0], err)
		}
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}
