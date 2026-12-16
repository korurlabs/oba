package shrine

import (
	"encoding/json"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	idFolderNew = "f0000000-0000-4000-8000-0000000000aa"
	idFolderSub = "f0000000-0000-4000-8000-0000000000bb"
)

// importAPI serves a library with the folder Legal at the root holding "legal" (another case),
// where Legal already holds a.txt. It records the folders created and the files uploaded, and
// refuses the upload of c.txt.
func importAPI(t *testing.T) (*clitest.MockAPI, *[]string) {
	t.Helper()
	api := documentAPI(t)
	var mu sync.Mutex
	writes := []string{}
	api.Respond("GET "+foldersURL, http.StatusOK, `{"data":[`+folderJSON(idFolderLegal, "null", "Legal", "1")+`,`+
		folderJSON(idFolderNDA, `"`+idFolderLegal+`"`, "legal", "0")+`]}`)
	api.Handle("GET "+documentsURL, func(w http.ResponseWriter, r *http.Request) {
		data := ""
		if r.URL.Query().Get("folderId") == idFolderLegal {
			data = fileDocumentJSON("a.txt", "a.txt", `"`+idFolderLegal+`"`, "")
		}
		clitest.WriteJSON(w, `{"data":[`+data+`],"pagination":{"currentPage":1,"last":true}}`)
	})
	api.Handle("POST "+foldersURL, func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			Name     string `json:"name"`
			ParentID string `json:"parentId"`
		}
		_ = json.NewDecoder(r.Body).Decode(&req)
		id := idFolderNew
		if req.Name == "Sub" {
			id = idFolderSub
		}
		mu.Lock()
		writes = append(writes, "folder "+req.Name+" in "+req.ParentID)
		mu.Unlock()
		clitest.WriteJSON(w, `{"data":`+folderJSON(id, `"`+req.ParentID+`"`, req.Name, "0")+`}`)
	})
	api.Handle("POST "+documentFilesURL, func(w http.ResponseWriter, r *http.Request) {
		parts := clitest.ReadMultipart(t, r)
		mu.Lock()
		writes = append(writes, "file "+parts["file"].FileName+" in "+parts["folderId"].Data)
		mu.Unlock()
		if parts["file"].FileName == "c.txt" {
			w.WriteHeader(http.StatusUnprocessableEntity)
			clitest.WriteJSON(w, `{"error":{"code":"GEN_VAL_001","message":"refused"}}`)
			return
		}
		w.WriteHeader(http.StatusCreated)
		clitest.WriteJSON(w, `{"data":`+fileDocumentJSON("x", parts["file"].FileName, "null", "")+`}`)
	})
	return api, &writes
}

// importTree is the local tree: a.txt already stored, OS junk, a hidden directory, the existing
// folder in another case with a file the API refuses, and a new nested folder.
func importTree(t *testing.T) string {
	return writeTree(t, map[string]string{
		"a.txt":             "a",
		"b.txt":             "b",
		".DS_Store":         "junk",
		".claude/x.md":      "x",
		"LEGAL/c.txt":       "c",
		"LEGAL/Thumbs.db":   "junk",
		"LEGAL/Sub/d.txt":   "d",
		"LEGAL/desktop.ini": "junk",
	})
}

func TestDocumentImportCopiesTheTree(t *testing.T) {
	api, writes := importAPI(t)
	dir := importTree(t)

	out, _, err := runCLI(t, "", "document", "import", dir, "--folder", idFolderLegal)
	if err == nil || err.Error() != "1 of the paths failed" {
		t.Fatalf("err = %v", err)
	}
	// Entries come in byte order of their names, so upper case before lower case.
	want := []string{
		"folder .claude in " + idFolderLegal,
		"file x.md in " + idFolderNew,
		"folder Sub in " + idFolderNDA,
		"file d.txt in " + idFolderSub,
		"file c.txt in " + idFolderNDA,
		"file b.txt in " + idFolderLegal,
	}
	if strings.Join(*writes, "\n") != strings.Join(want, "\n") {
		t.Errorf("writes =\n%s\nwant\n%s", strings.Join(*writes, "\n"), strings.Join(want, "\n"))
	}
	for _, line := range []string{
		"Skipped " + filepath.Join(dir, "a.txt") + ": a document with that title exists",
		"Failed " + filepath.Join(dir, "LEGAL", "c.txt") + ": GEN_VAL_001: refused",
		"Folders created: 2. Files uploaded: 3. Skipped: 1. Failed: 1.",
		"  failed: " + filepath.Join(dir, "LEGAL", "c.txt"),
	} {
		if !strings.Contains(out, line) {
			t.Errorf("out misses %q:\n%s", line, out)
		}
	}
	if strings.Contains(out, "DS_Store") || strings.Contains(out, "Thumbs.db") || strings.Contains(out, "desktop.ini") {
		t.Errorf("OS junk imported:\n%s", out)
	}
	if got := api.Request("GET " + documentsURL).Path; got != documentsURL {
		t.Errorf("lookup path = %q", got)
	}
}

func TestDocumentImportDryRunChangesNothing(t *testing.T) {
	api, writes := importAPI(t)
	dir := importTree(t)

	out, _, err := runCLI(t, "", "document", "import", dir, "--folder", idFolderLegal, "--dry-run")
	if err != nil {
		t.Fatal(err)
	}
	if len(*writes) != 0 {
		t.Errorf("writes = %v", *writes)
	}
	for _, r := range api.Requests() {
		if r.Method != http.MethodGet {
			t.Errorf("dry run sent %s %s", r.Method, r.Path)
		}
	}
	for _, line := range []string{
		"Would upload " + filepath.Join(dir, "b.txt"),
		"Would create folder " + filepath.Join(dir, ".claude"),
		"Would upload " + filepath.Join(dir, ".claude", "x.md"),
		"Would upload " + filepath.Join(dir, "LEGAL", "c.txt"),
		"Would create folder " + filepath.Join(dir, "LEGAL", "Sub"),
		"Skipped " + filepath.Join(dir, "a.txt"),
		"Dry run, nothing changed. Folders created: 2. Files uploaded: 4. Skipped: 1. Failed: 0.",
	} {
		if !strings.Contains(out, line) {
			t.Errorf("out misses %q:\n%s", line, out)
		}
	}
}

func TestDocumentImportRefusesAMissingTargetFolder(t *testing.T) {
	api := documentAPI(t)
	api.Respond("GET "+foldersURL, http.StatusOK, `{"data":[]}`)
	_, _, err := runCLI(t, "", "document", "import", t.TempDir(), "--folder", idFolderLegal)
	if err == nil || !strings.Contains(err.Error(), "not found in this organization") {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestDocumentImportRefusesSymbolicLinks(t *testing.T) {
	_, writes := importAPI(t)
	outside := writeTree(t, map[string]string{"secret.txt": "s", "inner/e.txt": "e"})
	dir := writeTree(t, map[string]string{"b.txt": "b"})
	if err := os.Symlink(filepath.Join(outside, "secret.txt"), filepath.Join(dir, "file-link")); err != nil {
		t.Fatal(err)
	}
	if err := os.Symlink(filepath.Join(outside, "inner"), filepath.Join(dir, "dir-link")); err != nil {
		t.Fatal(err)
	}

	out, _, err := runCLI(t, "", "document", "import", dir, "--folder", idFolderLegal)
	if err == nil || err.Error() != "2 of the paths failed" {
		t.Fatalf("err = %v", err)
	}
	if want := "file b.txt in " + idFolderLegal; strings.Join(*writes, "\n") != want {
		t.Errorf("writes = %v, want only %q", *writes, want)
	}
	for _, line := range []string{
		"Failed " + filepath.Join(dir, "file-link") + ": is a symbolic link",
		"Failed " + filepath.Join(dir, "dir-link") + ": is a symbolic link",
		"Folders created: 0. Files uploaded: 1. Skipped: 0. Failed: 2.",
		"  failed: " + filepath.Join(dir, "file-link"),
		"  failed: " + filepath.Join(dir, "dir-link"),
	} {
		if !strings.Contains(out, line) {
			t.Errorf("out misses %q:\n%s", line, out)
		}
	}
	if strings.Contains(out, "secret.txt") || strings.Contains(out, "e.txt") {
		t.Errorf("a link was followed:\n%s", out)
	}
}
