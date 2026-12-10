package page

import (
	"encoding/json"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/kalkan/page"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	moveURL   = pagePath + "/position"
	lawsID    = "r3"
	lawsURL   = pagesPath + "/" + lawsID
	ismsURL   = pagesPath + "/r2"
	movedJSON = `{"data":{"id":"` + pageID + `","parentId":"r2","rootId":"r2","slug":"plans","path":"isms/plans",` +
		`"compliance":false,"version":4,"level":"MANAGE","updatedAt":"2026-12-11T10:00:00Z","translations":[]}}`
)

// moveTreeJSON holds three roots: engineering with plans and q4 below it, isms with one child, and
// laws without children.
const moveTreeJSON = `{"data":[` +
	`{"id":"r1","slug":"engineering","path":"engineering","position":0,"compliance":false,"titles":{},"level":"MANAGE"},` +
	`{"id":"` + pageID + `","parentId":"r1","rootId":"r1","slug":"plans","path":"engineering/plans","position":0,"compliance":false,"titles":{}},` +
	`{"id":"p3","parentId":"` + pageID + `","rootId":"r1","slug":"q4","path":"engineering/plans/q4","position":0,"compliance":false,"titles":{}},` +
	`{"id":"r2","slug":"isms","path":"isms","position":1,"compliance":true,"titles":{},"level":"MANAGE"},` +
	`{"id":"c1","parentId":"r2","rootId":"r2","slug":"controls","path":"isms/controls","position":0,"compliance":true,"titles":{}},` +
	`{"id":"` + lawsID + `","slug":"laws","path":"laws","position":2,"compliance":false,"titles":{},"level":"MANAGE"}` +
	`]}`

// newMoveAPI serves the tree and the detail of engineering/plans (version 3).
func newMoveAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	api := newPageAPI(t, false)
	api.Respond("GET "+pagesPath, http.StatusOK, moveTreeJSON)
	api.Respond("GET "+pagePath, http.StatusOK, detailJSON)
	return api
}

// moveBody is the body of the one PATCH the run sent.
func moveBody(t *testing.T, api *clitest.MockAPI, route string) string {
	t.Helper()
	return api.Request("PATCH " + route).Body
}

func TestPageMoveAppendsUnderTheTargetByDefault(t *testing.T) {
	api := newMoveAPI(t)
	api.Respond("PATCH "+moveURL, http.StatusOK, movedJSON)

	out, _, err := runCLI(t, "", "kalkan", "page", "move", "/engineering/plans/", "--to", "isms")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Moved page engineering/plans to isms/plans\n" {
		t.Errorf("out = %q", out)
	}
	if got := strings.Join(api.Calls(), ";"); got != "GET "+pagesPath+";GET "+pagePath+";PATCH "+moveURL {
		t.Errorf("calls = %v", got)
	}
	// isms has one live child, so the page goes to position 1; the version is the one just read.
	if body := moveBody(t, api, moveURL); body != `{"parentId":"r2","position":1,"version":3}` {
		t.Errorf("body = %s", body)
	}
}

// Moving a page last under its own parent does not count the page itself among the children.
func TestPageMoveLastUnderItsOwnParent(t *testing.T) {
	api := newMoveAPI(t)
	api.Respond("PATCH "+moveURL, http.StatusOK, movedJSON)

	if _, _, err := runCLI(t, "", "kalkan", "page", "move", "engineering/plans", "--to", "engineering"); err != nil {
		t.Fatal(err)
	}
	if body := moveBody(t, api, moveURL); body != `{"parentId":"r1","position":0,"version":3}` {
		t.Errorf("body = %s", body)
	}
}

// Sibling positions have gaps once a page is deleted or moved away, so the default follows the
// highest one rather than the number of siblings, and the moved page's own position is ignored.
func TestPageMoveLastAfterGappedSiblings(t *testing.T) {
	api := newPageAPI(t, false)
	api.Respond("GET "+pagesPath, http.StatusOK, `{"data":[`+
		`{"id":"r2","slug":"isms","path":"isms","position":0,"compliance":true,"titles":{},"level":"MANAGE"},`+
		`{"id":"c1","parentId":"r2","rootId":"r2","slug":"controls","path":"isms/controls","position":0,"compliance":true,"titles":{}},`+
		`{"id":"c2","parentId":"r2","rootId":"r2","slug":"risks","path":"isms/risks","position":5,"compliance":true,"titles":{}},`+
		`{"id":"`+pageID+`","parentId":"r2","rootId":"r2","slug":"plans","path":"isms/plans","position":9,"compliance":false,"titles":{}}`+
		`]}`)
	api.Respond("GET "+pagePath, http.StatusOK, detailJSON)
	api.Respond("PATCH "+moveURL, http.StatusOK, movedJSON)

	if _, _, err := runCLI(t, "", "kalkan", "page", "move", "isms/plans", "--to", "isms"); err != nil {
		t.Fatal(err)
	}
	if body := moveBody(t, api, moveURL); body != `{"parentId":"r2","position":6,"version":3}` {
		t.Errorf("body = %s", body)
	}
}

func TestPageMoveRootUnderAPageAtAPosition(t *testing.T) {
	api := newPageAPI(t, false)
	api.Respond("GET "+pagesPath, http.StatusOK, moveTreeJSON)
	api.Respond("GET "+lawsURL, http.StatusOK, `{"data":{"id":"r3","slug":"laws","path":"laws","version":7,"level":"MANAGE","translations":[]}}`)
	api.Respond("PATCH "+lawsURL+"/position", http.StatusOK,
		`{"data":{"id":"r3","parentId":"c1","rootId":"r2","slug":"laws","path":"isms/controls/laws","version":8,"level":"MANAGE","translations":[]}}`)

	out, _, err := runCLI(t, "", "kalkan", "page", "move", "laws", "--to", "isms/controls", "--position", "0")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Moved page laws to isms/controls/laws\n" {
		t.Errorf("out = %q", out)
	}
	if body := moveBody(t, api, lawsURL+"/position"); body != `{"parentId":"c1","position":0,"version":7}` {
		t.Errorf("body = %s", body)
	}
}

func TestPageMoveReordersARootWithANullParent(t *testing.T) {
	api := newPageAPI(t, false)
	api.Respond("GET "+pagesPath, http.StatusOK, moveTreeJSON)
	api.Respond("GET "+ismsURL, http.StatusOK, `{"data":{"id":"r2","slug":"isms","path":"isms","version":2,"level":"MANAGE","translations":[]}}`)
	api.Respond("PATCH "+ismsURL+"/position", http.StatusOK,
		`{"data":{"id":"r2","slug":"isms","path":"isms","version":3,"level":"MANAGE","translations":[]}}`)

	out, _, err := runCLI(t, "", "kalkan", "page", "move", "isms", "--position", "0")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Moved root page isms to position 0\n" {
		t.Errorf("out = %q", out)
	}
	if body := moveBody(t, api, ismsURL+"/position"); body != `{"parentId":null,"position":0,"version":2}` {
		t.Errorf("body = %s", body)
	}
}

// With --json the result is the moved page, not the tree or the detail read before the move.
func TestPageMoveJSONIsTheMovedPage(t *testing.T) {
	api := newMoveAPI(t)
	api.Respond("PATCH "+moveURL, http.StatusOK, movedJSON)
	buf := captureJSON(t)

	if _, _, err := runCLI(t, "", "kalkan", "page", "move", "engineering/plans", "--to", "isms"); err != nil {
		t.Fatal(err)
	}
	var moved client.KalkanPageDetail
	if err := json.Unmarshal([]byte(flushJSON(t, buf)), &moved); err != nil {
		t.Fatal(err)
	}
	if moved.Path != "isms/plans" || moved.Version != 4 || moved.RootID != "r2" {
		t.Errorf("json page = %+v", moved)
	}
}

func TestPageMoveSurfacesARefusal(t *testing.T) {
	api := newMoveAPI(t)
	api.Respond("PATCH "+moveURL, http.StatusUnprocessableEntity,
		`{"error":{"code":"KLK_VAL_004","message":"The page cannot move there.","errorValues":{"reason":"OWN_SUBTREE"}}}`)

	_, _, err := runCLI(t, "", "kalkan", "page", "move", "engineering/plans", "--to", "engineering/plans/q4")
	if client.ExitCode(err) != 1 || !strings.Contains(err.Error(), "KLK_VAL_004: The page cannot move there.") ||
		!strings.Contains(err.Error(), "reason: OWN_SUBTREE") {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
}

func TestPageMoveUnknownTargetExits2WithoutAWrite(t *testing.T) {
	api := newPageAPI(t, false)
	api.Respond("GET "+pagesPath, http.StatusOK, moveTreeJSON)

	_, _, err := runCLI(t, "", "kalkan", "page", "move", "engineering/plans", "--to", "company/legal")
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "No page at company/legal") {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
	if got := strings.Join(api.Calls(), ";"); got != "GET "+pagesPath {
		t.Errorf("calls = %v", got)
	}
}

func TestPageMoveRefusesBadInputBeforeAnyCall(t *testing.T) {
	cases := []struct {
		name string
		args []string
		want string
	}{
		{"no target", []string{"engineering/plans"}, page.ErrMoveNeedsTarget.Error()},
		{"negative position", []string{"isms", "--position", "-1"}, "--position must be 0 or more"},
		{"bad target path", []string{"engineering/plans", "--to", "a//b"}, ""},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			api := newPageAPI(t, false)
			_, _, err := runCLI(t, "", append([]string{"kalkan", "page", "move"}, tc.args...)...)
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Fatalf("err = %v, want %q", err, tc.want)
			}
			noCalls(t, api)
		})
	}
}
