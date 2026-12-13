package shrine

import (
	"net/http"
	"strings"
	"testing"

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
