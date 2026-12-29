package ticket

import (
	"encoding/json"
	"net"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	storedToken = "Bearer access-token"

	boardsURL    = "/kazan/boards"
	newTicketURL = "/kazan/boards/" + idOps + "/tickets"
	sprintsURL   = "/kazan/boards/" + idOps + "/sprints"
	backlogURL   = "/kazan/boards/" + idOps + "/backlog"

	createdBody = `{"data":{"id":"` + idT43 + `","key":"OPS-43","title":"Logout","status":"TODO"}}`

	ignoredToken = "OBA_TOKEN is ignored in a cloud run"
)

// newCloudTicketAPI is newTicketAPI for a cloud run: OBA_API_URL points at the mock and /users/me
// answers for the agent in Acme. A VM of a cloud run stores no default board. A stored session,
// signed in to Beta, and OBA_TOKEN are present, so a call that used either one would show.
func newCloudTicketAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	api := newTicketAPI(t)
	clitest.SetupHome(t)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDBeta)
	api.Respond("GET /users/me", http.StatusOK, clitest.UserMeJSON)
	api.Respond("POST "+newTicketURL, http.StatusCreated, createdBody)
	api.Respond("GET "+ticketURL, http.StatusOK, plainDetail(""))
	t.Setenv("CLAUDE_CODE_REMOTE", "true")
	t.Setenv("OBA_API_URL", api.URL())
	t.Setenv("OBA_TOKEN", "oat_must_not_be_sent")
	return api
}

// checkUnsigned fails the test when a request carried a credential, or when a request but the
// agent's own profile read did not name the agent's organization. It reads every request, the
// read of the API document included.
func checkUnsigned(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	for _, req := range api.Requests() {
		if req.Auth != "" {
			t.Errorf("%s %s carried Authorization %q", req.Method, req.Path, req.Auth)
		}
		if req.Method+" "+req.Path != "GET /users/me" && req.Org != clitest.OrgIDAcme {
			t.Errorf("%s %s went to organization %q, want the agent's %q", req.Method, req.Path, req.Org, clitest.OrgIDAcme)
		}
	}
}

// requestLines is every request the mock received, the read of the API document included.
func requestLines(api *clitest.MockAPI) string {
	var lines []string
	for _, req := range api.Requests() {
		lines = append(lines, req.Method+" "+req.Path)
	}
	return strings.Join(lines, ",")
}

// In a cloud run the VM holds no credential: the proxy adds the agent token, so neither the stored
// session nor OBA_TOKEN may sign a create or any lookup it makes.
func TestCloudTicketCreateSendsNoCredential(t *testing.T) {
	file := filepath.Join(t.TempDir(), "log.txt")
	if err := os.WriteFile(file, []byte("boom"), 0o600); err != nil {
		t.Fatal(err)
	}
	const start = "GET /users/me,GET /v3/api-docs,GET " + boardsURL + ","
	for _, tc := range []struct {
		name          string
		flags         []string
		requests      string
		field, id     string
		absentInstead string
	}{
		{"sprint", []string{"--board", "OPS", "--sprint", "Sprint 3"},
			start + "GET " + sprintsURL + ",POST " + newTicketURL, "sprintId", idSprint3, "backlogId"},
		{"backlog", []string{"--board", "OPS"},
			start + "GET " + backlogURL + ",POST " + newTicketURL, "backlogId", idBacklog, "sprintId"},
		{"attachment", []string{"--board", "OPS", "--attach", file},
			start + "GET " + backlogURL + ",POST /storage/attachments/exists,POST " + newTicketURL + ",POST /storage/attachments",
			"backlogId", idBacklog, "sprintId"},
	} {
		t.Run(tc.name, func(t *testing.T) {
			api := newCloudTicketAPI(t)
			api.Respond("POST /storage/attachments/exists", http.StatusOK, `{"data":{"exists":false}}`)
			api.Respond("POST /storage/attachments", http.StatusOK, `{"data":[{"id":"a1","fileName":"log.txt"}]}`)

			out, errOut, err := createTicket(t, newTicket("Logout", ""), tc.flags...)
			if err != nil {
				t.Fatal(err)
			}
			if !strings.Contains(out, "Created ticket OPS-43: Logout\n") || !strings.Contains(errOut, ignoredToken) {
				t.Errorf("stdout %q, stderr %q", out, errOut)
			}
			if got := requestLines(api); got != tc.requests {
				t.Errorf("requests = %s, want %s", got, tc.requests)
			}
			body := bodyOf(t, api, "POST "+newTicketURL)
			if _, ok := body[tc.absentInstead]; ok || body[tc.field] != tc.id {
				t.Errorf("body = %v, want %s %s and no %s", body, tc.field, tc.id, tc.absentInstead)
			}
			checkUnsigned(t, api)
		})
	}
}

// A run keeps the key and the id of the ticket it created, so --json holds that ticket only, not
// the agent's user or the boards read on the way.
func TestCloudTicketCreateJSONPrintsTheKeyAndTheID(t *testing.T) {
	api := newCloudTicketAPI(t)
	buf := withJSON(t)

	if _, _, err := createTicket(t, newTicket("Logout", ""), "--board", "OPS"); err != nil {
		t.Fatal(err)
	}
	got := flush(t, buf)
	var created struct {
		ID  string `json:"id"`
		Key string `json:"key"`
	}
	if err := json.Unmarshal([]byte(got), &created); err != nil {
		t.Fatalf("json %q: %v", got, err)
	}
	if created.Key != "OPS-43" || created.ID != idT43 {
		t.Errorf("json =\n%s", got)
	}
	if strings.Contains(got, "defaultOrganizationId") || strings.Contains(got, "childBoards") || strings.Contains(got, "Kagi") {
		t.Errorf("json holds a lookup:\n%s", got)
	}
	checkUnsigned(t, api)
}

// Without --board there is no board to create on, and nothing may be created on a guessed one.
func TestCloudTicketCreateWithoutABoardCreatesNothing(t *testing.T) {
	api := newCloudTicketAPI(t)

	_, _, err := createTicket(t, newTicket("Logout", ""))
	const want = "No board selected. Run 'oba kazan board use <board>'."
	if err == nil || err.Error() != want {
		t.Fatalf("err = %v, want %s", err, want)
	}
	for _, req := range api.Requests() {
		if req.Method == http.MethodPost {
			t.Errorf("sent %s %s", req.Method, req.Path)
		}
	}
	checkUnsigned(t, api)
}

// A run reads how its ticket ended with the agent's token alone.
func TestCloudTicketGetByKeySendsNoCredential(t *testing.T) {
	api := newCloudTicketAPI(t)

	out, errOut, err := runCLI(t, "", "kazan", "ticket", "get", "OPS-42")
	if err != nil {
		t.Fatal(err)
	}
	for _, part := range []string{"OPS-42", "Login crash", "TODO"} {
		if !strings.Contains(out, part) {
			t.Errorf("out lacks %q:\n%s", part, out)
		}
	}
	if !strings.Contains(errOut, ignoredToken) {
		t.Errorf("stderr %q", errOut)
	}
	want := "GET /users/me,GET " + boardsURL + ",GET /kazan/tickets,GET " + ticketURL
	if got := requestLines(api); got != want {
		t.Errorf("requests = %s, want %s", got, want)
	}
	checkUnsigned(t, api)
}

// The proxy adds the network secret by host, and a followed redirect would carry the ticket and
// the organization header to another place. A cloud run follows none, on the write and on every
// lookup: the 3xx answer itself is the refusal. The duplicate check of an attachment is not listed,
// since a failed check only warns and the create goes on.
func TestCloudTicketFollowsNoRedirect(t *testing.T) {
	var elsewhere atomic.Int32
	target := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		elsewhere.Add(1)
		clitest.WriteJSON(w, createdBody)
	}))
	t.Cleanup(target.Close)

	create := []string{"create", "--board", "OPS"}
	createInSprint := []string{"create", "--board", "OPS", "--sprint", "Sprint 3"}
	get := []string{"get", "OPS-42"}
	every := []int{http.StatusMovedPermanently, http.StatusFound, http.StatusSeeOther,
		http.StatusTemporaryRedirect, http.StatusPermanentRedirect}
	one := []int{http.StatusTemporaryRedirect}

	for _, tc := range []struct {
		name, route string
		args        []string
		statuses    []int
	}{
		{"create", "POST " + newTicketURL, create, every},
		{"ticket read", "GET " + ticketURL, get, every},
		{"users me on create", "GET /users/me", create, one},
		{"users me on get", "GET /users/me", get, one},
		{"API document", "GET /v3/api-docs", create, one},
		{"board list on create", "GET " + boardsURL, create, one},
		{"board list on get", "GET " + boardsURL, get, one},
		{"sprints", "GET " + sprintsURL, createInSprint, one},
		{"backlog", "GET " + backlogURL, create, one},
		{"key lookup", clitest.TicketKeyRoute("OPS-42"), get, one},
	} {
		for _, status := range tc.statuses {
			t.Run(tc.name+" "+strconv.Itoa(status), func(t *testing.T) {
				api := newCloudTicketAPI(t)
				var redirected atomic.Int32
				api.Handle(tc.route, func(w http.ResponseWriter, r *http.Request) {
					redirected.Add(1)
					http.Redirect(w, r, target.URL+r.URL.Path, status)
				})
				elsewhere.Store(0)

				out, _, err := runCLI(t, newTicket("Logout", ""), append([]string{"kazan", "ticket"}, tc.args...)...)
				if err == nil {
					t.Fatalf("a redirect was accepted:\n%s", out)
				}
				if code := client.ExitCode(err); code != 1 {
					t.Errorf("exit %d (%v), want 1", code, err)
				}
				if redirected.Load() == 0 {
					t.Errorf("%s was never called: %v", tc.route, err)
				}
				if n := elsewhere.Load(); n != 0 {
					t.Errorf("the redirect target received %d requests, want none", n)
				}
			})
		}
	}
}

// A call over plain http would cross the network in clear text, so it is refused before the first
// request. The unspecified address is not a loopback address, yet it reaches the mock, so a call
// that was made anyway would be recorded.
func TestCloudTicketRefusesAPlainHTTPHostBeforeAnyCall(t *testing.T) {
	for _, args := range [][]string{
		{"create", "--board", "OPS"},
		{"get", "OPS-42"},
	} {
		t.Run(args[0], func(t *testing.T) {
			api := newCloudTicketAPI(t)
			parsed, err := url.Parse(api.URL())
			if err != nil {
				t.Fatal(err)
			}
			t.Setenv("OBA_API_URL", "http://"+net.JoinHostPort("0.0.0.0", parsed.Port()))

			_, _, err = runCLI(t, newTicket("Logout", ""), append([]string{"kazan", "ticket"}, args...)...)
			if err == nil || !strings.Contains(err.Error(), "a cloud run calls the API over https only") {
				t.Errorf("err = %v", err)
			}
			if got := requestLines(api); got != "" {
				t.Errorf("requests = %s", got)
			}
		})
	}
}

// A refusal in a cloud run exits as on a laptop: 3 for a 403, 2 for a 404, 1 otherwise; a 401
// names the network secret, the only credential a cloud run has.
func TestCloudTicketRefusalKeepsItsExitCode(t *testing.T) {
	const (
		invalidToken = `{"error":{"code":"AGT_SEC_001","message":"Invalid token"}}`
		secret       = "refused the network secret of this cloud environment for 127.0.0.1"
	)
	create := []string{"create", "--board", "OPS"}
	get := []string{"get", "OPS-42"}
	for _, tc := range []struct {
		name, route, body string
		args              []string
		status, exit      int
		message           string
	}{
		{"users me 401", "GET /users/me", invalidToken, create, http.StatusUnauthorized, 1, secret},
		{"board list 401", "GET " + boardsURL, invalidToken, get, http.StatusUnauthorized, 1, secret},
		{"create 401", "POST " + newTicketURL, invalidToken, create, http.StatusUnauthorized, 1, secret},
		{"ticket read 401", "GET " + ticketURL, invalidToken, get, http.StatusUnauthorized, 1, secret},
		{"create 403", "POST " + newTicketURL, `{"error":{"code":"KAZ_SEC_002","message":"User does not have sufficient board permissions."}}`,
			create, http.StatusForbidden, 3, "KAZ_SEC_002: User does not have sufficient board permissions."},
		{"ticket read 404", "GET " + ticketURL, `{"error":{"code":"KAZ_NOT_004","message":"Ticket not found."}}`,
			get, http.StatusNotFound, 2, "KAZ_NOT_004: Ticket not found."},
	} {
		t.Run(tc.name, func(t *testing.T) {
			api := newCloudTicketAPI(t)
			api.Respond(tc.route, tc.status, tc.body)

			_, _, err := runCLI(t, newTicket("Logout", ""), append([]string{"kazan", "ticket"}, tc.args...)...)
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

// Only creating and reading a ticket work without a person's sign-in: a cloud session that holds
// none is refused every other command before any call.
func TestCloudTicketChangesNeedASignIn(t *testing.T) {
	for _, tc := range []struct {
		stdin string
		args  []string
	}{
		{`{"title":"Changed"}`, []string{"update", "OPS-42"}},
		{"", []string{"delete", "OPS-42"}},
		{"", []string{"restore", idT42}},
		{"", []string{"move", "OPS-42", "--backlog"}},
		{"", []string{"bulk-move", "--tickets", "OPS-42", "--backlog"}},
		{"", []string{"bulk-delete", "--tickets", "OPS-42", "--yes"}},
		{"", []string{"order", "OPS-42", "--order", "1"}},
		{"", []string{"list"}},
		{"", []string{"all"}},
		{"", []string{"mine"}},
		{"", []string{"reminders", "OPS-42"}},
	} {
		t.Run(tc.args[0], func(t *testing.T) {
			clitest.SetupHome(t)
			clitest.FakeTerminal(t, &stdinIsTerminal, false)
			t.Setenv("CLAUDE_CODE_REMOTE", "true")
			api := clitest.NewMockAPI(t)
			t.Setenv("OBA_API_URL", api.URL())

			_, _, err := runCLI(t, tc.stdin, append([]string{"kazan", "ticket"}, tc.args...)...)
			if err == nil || !strings.Contains(err.Error(), "You are not logged in. Run 'oba login'.") {
				t.Errorf("err = %v", err)
			}
			if got := requestLines(api); got != "" {
				t.Errorf("requests = %s", got)
			}
		})
	}
}

// The help of create lists the live fields, so it reads the API document as the create does:
// without a credential.
func TestCloudTicketCreateHelpSendsNoCredential(t *testing.T) {
	api := newCloudTicketAPI(t)

	out, _, err := runCLI(t, "", "kazan", "ticket", "create", "--help")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, `"missionRank": string,  (required)`) {
		t.Errorf("help =\n%s", out)
	}
	checkUnsigned(t, api)
}

// Changing a ticket needs a sign-in, so its help does not read the live fields without a credential
// either: it says why they are missing, still succeeds and sends nothing.
func TestCloudTicketUpdateHelpNeedsASignIn(t *testing.T) {
	clitest.SetupHome(t)
	t.Setenv("CLAUDE_CODE_REMOTE", "true")
	api := clitest.NewMockAPI(t)
	t.Setenv("OBA_API_URL", api.URL())

	out, _, err := runCLI(t, "", "kazan", "ticket", "update", "--help")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Fields unavailable: You are not logged in") {
		t.Errorf("help =\n%s", out)
	}
	if got := requestLines(api); got != "" {
		t.Errorf("requests = %s", got)
	}
}

// On a laptop create and get sign in as every other command does: the stored session's token and
// organization on each request, and no lookup of /users/me.
func TestLaptopTicketCreateAndGetSignWithTheStoredSession(t *testing.T) {
	api := newTicketAPI(t)
	api.Respond("POST "+newTicketURL, http.StatusCreated, createdBody)
	api.Respond("GET "+ticketURL, http.StatusOK, plainDetail(""))

	if _, _, err := createTicket(t, newTicket("Logout", "")); err != nil {
		t.Fatal(err)
	}
	if _, _, err := runCLI(t, "", "kazan", "ticket", "get", "OPS-42"); err != nil {
		t.Fatal(err)
	}
	want := "GET /v3/api-docs,GET " + backlogURL + ",POST " + newTicketURL +
		",GET " + boardsURL + ",GET /kazan/tickets,GET " + ticketURL
	if got := requestLines(api); got != want {
		t.Errorf("requests = %s, want %s", got, want)
	}
	for _, req := range api.Requests() {
		if req.Auth != storedToken || req.Org != clitest.OrgIDAcme {
			t.Errorf("%s %s: Authorization %q, organization %q", req.Method, req.Path, req.Auth, req.Org)
		}
	}
}
