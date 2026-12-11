package shrine

import (
	"errors"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	idFolderLegal = "f0000000-0000-4000-8000-000000000001"
	idFolderNDA   = "f0000000-0000-4000-8000-000000000002"
	idFolderAdmin = "f0000000-0000-4000-8000-000000000003"
	foldersURL    = "/document-folders"
)

// folderJSON is a folder as GET /document-folders returns it; parent is the JSON of parentId.
func folderJSON(id, parent, name, count string) string {
	return `{"id":"` + id + `","parentId":` + parent + `,"name":"` + name + `","documentCount":` + count +
		`,"updatedBy":{"id":"u1","displayName":"Ada"},"updatedAt":"2026-12-01T10:00:00Z"}`
}

func TestDocumentFolderListPrintsTheTree(t *testing.T) {
	api := documentAPI(t)
	api.Respond("GET "+foldersURL, http.StatusOK, `{"data":[`+
		folderJSON(idFolderAdmin, "null", "admin", "0")+`,`+
		folderJSON(idFolderLegal, "null", "Legal", "2")+`,`+
		folderJSON(idFolderNDA, `"`+idFolderLegal+`"`, "NDA", "5")+`]}`)

	out, _, err := runCLI(t, "", "document", "folder", "list")
	if err != nil {
		t.Fatal(err)
	}
	want := "NAME   DOCUMENTS  ID\n" +
		"admin  0          " + idFolderAdmin + "\n" +
		"Legal  2          " + idFolderLegal + "\n" +
		"  NDA  5          " + idFolderNDA + "\n"
	if out != want {
		t.Errorf("out =\n%s\nwant\n%s", out, want)
	}
	if calls := api.Calls(); len(calls) != 1 || calls[0] != "GET "+foldersURL {
		t.Errorf("calls = %v", calls)
	}
	if org := api.Request("GET " + foldersURL).Org; org != clitest.OrgIDAcme {
		t.Errorf("X-Organization-ID = %q", org)
	}
}

func TestDocumentFolderListEmpty(t *testing.T) {
	api := documentAPI(t)
	api.Respond("GET "+foldersURL, http.StatusOK, `{"data":[]}`)
	out, _, err := runCLI(t, "", "document", "folder", "list")
	if err != nil {
		t.Fatal(err)
	}
	if out != "No document folders.\n" {
		t.Errorf("out = %q", out)
	}
}

func TestDocumentFolderListReportsRefusal(t *testing.T) {
	api := documentAPI(t)
	api.Respond("GET "+foldersURL, http.StatusForbidden, `{"error":{"code":"ORG_SEC_003","message":"Insufficient role"}}`)
	_, _, err := runCLI(t, "", "document", "folder", "list")
	if err == nil || !strings.Contains(err.Error(), "ORG_SEC_003") {
		t.Errorf("err = %v", err)
	}
}

func TestDocumentFolderListTakesNoArguments(t *testing.T) {
	api := documentAPI(t)
	if _, _, err := runCLI(t, "", "document", "folder", "list", "Legal"); err == nil {
		t.Error("want an error for an argument")
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func folderURL(id string) string { return foldersURL + "/" + id }

func TestDocumentFolderCreateAtTheRoot(t *testing.T) {
	api := documentAPI(t)
	api.Respond("POST "+foldersURL, http.StatusCreated, `{"data":`+folderJSON(idFolderLegal, "null", "Legal", "0")+`}`)
	out, _, err := runCLI(t, "", "document", "folder", "create", "  Legal ")
	if err != nil || out != `Created document folder "Legal" (`+idFolderLegal+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request("POST " + foldersURL).Body; body != `{"name":"Legal","parentId":null}` {
		t.Errorf("body = %s", body)
	}
	if org := api.Request("POST " + foldersURL).Org; org != clitest.OrgIDAcme {
		t.Errorf("X-Organization-ID = %q", org)
	}
}

func TestDocumentFolderCreateUnderAParent(t *testing.T) {
	api := documentAPI(t)
	api.Respond("POST "+foldersURL, http.StatusCreated,
		`{"data":`+folderJSON(idFolderNDA, `"`+idFolderLegal+`"`, "NDA", "0")+`}`)
	if _, _, err := runCLI(t, "", "document", "folder", "create", "NDA", "--parent", idFolderLegal); err != nil {
		t.Fatal(err)
	}
	want := `{"name":"NDA","parentId":"` + idFolderLegal + `"}`
	if body := api.Request("POST " + foldersURL).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestDocumentFolderWritesRefuseBadInputWithoutACall(t *testing.T) {
	cases := [][]string{
		{"create", " "},
		{"create", "a/b"},
		{"create", "NDA", "--parent", "Legal"},
		{"rename", "Legal", "NDA"},
		{"rename", idFolderLegal, `a\b`},
		{"delete", "Legal", "--yes"},
	}
	for _, args := range cases {
		api := documentAPI(t)
		if _, _, err := runCLI(t, "", append([]string{"document", "folder"}, args...)...); err == nil {
			t.Errorf("%v: want an error", args)
		}
		if calls := api.Calls(); len(calls) != 0 {
			t.Errorf("%v: calls = %v", args, calls)
		}
	}
}

func TestDocumentFolderCreateReportsNameTaken(t *testing.T) {
	api := documentAPI(t)
	api.Respond("POST "+foldersURL, http.StatusConflict, `{"error":{"code":"DOC_STA_003","message":"Folder name taken"}}`)
	_, _, err := runCLI(t, "", "document", "folder", "create", "Legal")
	if err == nil || !strings.Contains(err.Error(), "DOC_STA_003") {
		t.Errorf("err = %v", err)
	}
}

func TestDocumentFolderRename(t *testing.T) {
	api := documentAPI(t)
	api.Respond("PUT "+folderURL(idFolderLegal), http.StatusOK, `{"data":`+folderJSON(idFolderLegal, "null", "Contracts", "2")+`}`)
	out, _, err := runCLI(t, "", "document", "folder", "rename", idFolderLegal, " Contracts ")
	if err != nil || out != `Renamed document folder "Contracts" (`+idFolderLegal+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request("PUT " + folderURL(idFolderLegal)).Body; body != `{"name":"Contracts"}` {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestDocumentFolderDeleteWithoutTerminalDoesNotAsk(t *testing.T) {
	api := documentAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, false)
	api.Respond("DELETE "+folderURL(idFolderNDA), http.StatusNoContent, ``)
	out, _, err := runCLI(t, "", "document", "folder", "delete", idFolderNDA)
	if err != nil || out != "Deleted document folder "+idFolderNDA+"\n" {
		t.Errorf("out %q err %v", out, err)
	}
	if calls := api.Calls(); len(calls) != 1 || calls[0] != "DELETE "+folderURL(idFolderNDA) {
		t.Errorf("calls = %v", calls)
	}
}

func TestDocumentFolderDeleteAsksAndDeletes(t *testing.T) {
	api := documentAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	api.Respond("GET "+foldersURL, http.StatusOK, `{"data":[`+folderJSON(idFolderNDA, "null", "NDA", "0")+`]}`)
	api.Respond("DELETE "+folderURL(idFolderNDA), http.StatusNoContent, ``)
	out, _, err := runCLI(t, "y\n", "document", "folder", "delete", idFolderNDA)
	label := `"NDA" (` + idFolderNDA + ")"
	if err != nil || !strings.Contains(out, "Delete document folder "+label+"?") ||
		!strings.HasSuffix(out, "Deleted document folder "+label+"\n") {
		t.Errorf("out %q err %v", out, err)
	}
	api.Request("DELETE " + folderURL(idFolderNDA))
}

// An id typed in upper case names the same folder on a terminal as it does in a script.
func TestDocumentFolderDeleteAsksForAnUpperCaseID(t *testing.T) {
	api := documentAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	upper := strings.ToUpper(idFolderNDA)
	api.Respond("GET "+foldersURL, http.StatusOK, `{"data":[`+folderJSON(idFolderNDA, "null", "NDA", "0")+`]}`)
	api.Respond("DELETE "+folderURL(upper), http.StatusNoContent, ``)
	out, _, err := runCLI(t, "y\n", "document", "folder", "delete", upper)
	label := `"NDA" (` + idFolderNDA + ")"
	if err != nil || !strings.Contains(out, "Delete document folder "+label+"?") ||
		!strings.HasSuffix(out, "Deleted document folder "+label+"\n") {
		t.Errorf("out %q err %v", out, err)
	}
	api.Request("DELETE " + folderURL(upper))
}

func TestDocumentFolderDeleteAsksAndCancels(t *testing.T) {
	api := documentAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	api.Respond("GET "+foldersURL, http.StatusOK, `{"data":[`+folderJSON(idFolderNDA, "null", "NDA", "0")+`]}`)
	out, _, err := runCLI(t, "n\n", "document", "folder", "delete", idFolderNDA)
	if err != nil || !strings.HasSuffix(out, "Cancelled.\n") {
		t.Errorf("out %q err %v", out, err)
	}
	if calls := api.Calls(); len(calls) != 1 || calls[0] != "GET "+foldersURL {
		t.Errorf("calls = %v", calls)
	}
}

func TestDocumentFolderDeleteUnknownFolderIsNotFound(t *testing.T) {
	api := documentAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	api.Respond("GET "+foldersURL, http.StatusOK, `{"data":[`+folderJSON(idFolderLegal, "null", "Legal", "0")+`]}`)
	_, _, err := runCLI(t, "y\n", "document", "folder", "delete", idFolderNDA)
	var apiErr *client.APIError
	if !errors.As(err, &apiErr) || apiErr.Status != http.StatusNotFound ||
		apiErr.Message != "document folder "+idFolderNDA+" not found in this organization" {
		t.Errorf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestDocumentFolderDeleteReportsNotEmpty(t *testing.T) {
	api := documentAPI(t)
	api.Respond("DELETE "+folderURL(idFolderLegal), http.StatusConflict,
		`{"error":{"code":"DOC_STA_004","message":"Folder is not empty"}}`)
	_, _, err := runCLI(t, "", "document", "folder", "delete", idFolderLegal, "--yes")
	if err == nil || !strings.Contains(err.Error(), "DOC_STA_004") {
		t.Errorf("err = %v", err)
	}
}

func TestDocumentFolderMoveUnderAParentAndToTheRoot(t *testing.T) {
	for _, tt := range []struct {
		parent, parentJSON, wantOut string
	}{
		{idFolderLegal, `"` + idFolderLegal + `"`, "to folder " + idFolderLegal},
		{"Root", "null", "to the root"},
	} {
		api := documentAPI(t)
		moveURL := folderURL(idFolderNDA) + "/parent"
		api.Respond("PATCH "+moveURL, http.StatusOK, `{"data":`+folderJSON(idFolderNDA, tt.parentJSON, "NDA", "1")+`}`)
		out, _, err := runCLI(t, "", "document", "folder", "move", idFolderNDA, "--parent", tt.parent)
		if err != nil || out != `Moved document folder "NDA" (`+idFolderNDA+") "+tt.wantOut+"\n" {
			t.Fatalf("%s: out %q err %v", tt.parent, out, err)
		}
		if body := api.Request("PATCH " + moveURL).Body; body != `{"parentId":`+tt.parentJSON+`}` {
			t.Errorf("%s: body = %s", tt.parent, body)
		}
		if calls := api.Calls(); len(calls) != 1 {
			t.Errorf("%s: calls = %v", tt.parent, calls)
		}
		if org := api.Request("PATCH " + moveURL).Org; org != clitest.OrgIDAcme {
			t.Errorf("X-Organization-ID = %q", org)
		}
	}
}

func TestDocumentFolderMoveRefusesBadInputWithoutACall(t *testing.T) {
	for _, tt := range []struct {
		args    []string
		wantErr string
	}{
		{[]string{"Legal", "--parent", "root"}, `invalid document folder ID "Legal"`},
		{[]string{idFolderNDA}, "--parent is required: a folder ID or root"},
		{[]string{idFolderNDA, "--parent", "Legal"}, `--parent: invalid document folder ID "Legal"`},
	} {
		api := documentAPI(t)
		_, _, err := runCLI(t, "", append([]string{"document", "folder", "move"}, tt.args...)...)
		if err == nil || !strings.Contains(err.Error(), tt.wantErr) {
			t.Errorf("%v: err = %v, want %q", tt.args, err, tt.wantErr)
		}
		if calls := api.Calls(); len(calls) != 0 {
			t.Errorf("%v: calls = %v", tt.args, calls)
		}
	}
}

func TestDocumentFolderMoveIntoItsOwnSubtreeIsRefused(t *testing.T) {
	api := documentAPI(t)
	api.Respond("PATCH "+folderURL(idFolderLegal)+"/parent", http.StatusUnprocessableEntity,
		`{"error":{"code":"DOC_VAL_006","message":"A folder can not move into its own subtree"}}`)
	_, _, err := runCLI(t, "", "document", "folder", "move", idFolderLegal, "--parent", idFolderNDA)
	if err == nil || !strings.Contains(err.Error(), "DOC_VAL_006") {
		t.Errorf("err = %v", err)
	}
}
