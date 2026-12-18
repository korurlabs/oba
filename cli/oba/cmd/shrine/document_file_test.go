package shrine

import (
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	documentFilesURL = documentsURL + "/files"
)

// fileDocumentJSON is a FILE document as the API returns it; extra is appended to the object.
func fileDocumentJSON(title, fileName, folder, extra string) string {
	return `{"id":"` + idDocument + `","title":"` + title + `","type":null,"language":null,"entityType":null,` +
		`"entityId":null,"relationId":null,"relationName":null,"legalEntityId":null,"legalEntityShortName":null,` +
		`"templateId":null,"folderId":` + folder + `,"ready":true,"snapshotCount":0,"updatedBy":null,` +
		`"updatedAt":"2026-12-16T10:00:00Z","createdAt":"2026-12-16T10:00:00Z","kind":"FILE",` +
		`"fileName":"` + fileName + `","contentType":"application/pdf","fileSize":48213` + extra + `}`
}

// writeTree writes each file under a new directory and returns the directory.
func writeTree(t *testing.T, files map[string]string) string {
	t.Helper()
	root := t.TempDir()
	for name, content := range files {
		path := filepath.Join(root, name)
		if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
			t.Fatal(err)
		}
	}
	return root
}

func TestDocumentListAndGetShowTheStoredFile(t *testing.T) {
	api := documentAPI(t)
	api.Respond("GET "+documentsURL, http.StatusOK,
		`{"data":[`+fileDocumentJSON("Offerte", "Offerte Fabrikam.pdf", "null", "")+`],"pagination":{"currentPage":1,"last":true}}`)
	api.Respond("GET "+documentURL, http.StatusOK, `{"data":`+fileDocumentJSON("Offerte", "Offerte Fabrikam.pdf",
		`"`+idFolderLegal+`"`, `,"fileUrl":"https://blob/x?sig=s"`)+`}`)

	out, _, err := runCLI(t, "", "document", "list")
	if err != nil {
		t.Fatal(err)
	}
	lines := strings.Split(strings.TrimSpace(out), "\n")
	if !strings.Contains(lines[0], "KIND") || !strings.Contains(lines[0], "FILE  ") || !strings.Contains(lines[0], "SIZE") ||
		!strings.Contains(lines[1], "Offerte Fabrikam.pdf") || !strings.Contains(lines[1], "47.1 KB") {
		t.Errorf("out =\n%s", out)
	}
	out, _, err = runCLI(t, "", "document", "get", idDocument)
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{"Kind:          FILE", "File:          Offerte Fabrikam.pdf", "Size:          47.1 KB",
		"Folder:        folder " + idFolderLegal, "Content Type:  application/pdf"} {
		if !strings.Contains(out, want) {
			t.Errorf("out misses %q:\n%s", want, out)
		}
	}
	if strings.Contains(out, "sig=") {
		t.Errorf("signed URL printed:\n%s", out)
	}
}

func TestDocumentUploadStreamsANewFile(t *testing.T) {
	api := documentAPI(t)
	var parts map[string]clitest.FormPart
	var length int64
	api.Handle("POST "+documentFilesURL, func(w http.ResponseWriter, r *http.Request) {
		length = r.ContentLength
		parts = clitest.ReadMultipart(t, r)
		w.WriteHeader(http.StatusCreated)
		clitest.WriteJSON(w, `{"data":`+fileDocumentJSON("Offerte", "offerte.docx", `"`+idFolderLegal+`"`, "")+`}`)
	})
	path := filepath.Join(writeTree(t, map[string]string{"offerte.docx": "word bytes"}), "offerte.docx")

	out, _, err := runCLI(t, "", "document", "upload", path, "--folder", idFolderLegal, "--title", " Offerte ")
	if err != nil {
		t.Fatal(err)
	}
	if want := "Uploaded " + path + ` as document "Offerte" (` + idDocument + ") in folder " + idFolderLegal + "\n"; out != want {
		t.Errorf("out = %q, want %q", out, want)
	}
	if parts["file"].FileName != "offerte.docx" || parts["file"].Data != "word bytes" ||
		parts["folderId"].Data != idFolderLegal || parts["title"].Data != "Offerte" {
		t.Errorf("parts = %+v", parts)
	}
	if length <= 0 {
		t.Errorf("content length = %d, want the exact length", length)
	}
}

func TestDocumentUploadRefusesBadInputBeforeAnyCall(t *testing.T) {
	api := documentAPI(t)
	dir := writeTree(t, map[string]string{"a.txt": "a"})
	for _, args := range [][]string{
		{"document", "upload", filepath.Join(dir, "a.txt"), "--folder", "Legal"},
		{"document", "upload", idDocument, "x.html", "--folder", idFolderLegal},
		{"document", "upload", dir},
		{"document", "upload", filepath.Join(dir, "missing.txt")},
	} {
		if _, _, err := runCLI(t, "", args...); err == nil {
			t.Errorf("%v: want an error", args)
		}
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestDocumentDownloadWritesTheStoredFile(t *testing.T) {
	api := documentAPI(t)
	detail := fileDocumentJSON("Offerte", "../Offerte Fabrikam.pdf", "null", `,"fileUrl":"`+api.URL()+`/blob/f.pdf?sig=x"`)
	api.Respond("GET "+documentURL, http.StatusOK, `{"data":`+detail+`}`)
	api.Respond("GET /blob/f.pdf", http.StatusOK, "%PDF file")
	dir := t.TempDir()
	t.Chdir(dir)

	out, _, err := runCLI(t, "", "document", "download", idDocument)
	if err != nil || out != "Wrote -Offerte Fabrikam.pdf\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if data, _ := os.ReadFile(filepath.Join(dir, "-Offerte Fabrikam.pdf")); string(data) != "%PDF file" {
		t.Errorf("file = %q", data)
	}
	if _, _, err := runCLI(t, "", "document", "download", idDocument); err == nil || !strings.Contains(err.Error(), "--force") {
		t.Errorf("second download: err = %v", err)
	}
	if _, _, err := runCLI(t, "", "document", "download", idDocument, "--force", "-o", "out/copy.pdf"); err != nil {
		t.Errorf("download to a path: %v", err)
	}
	for _, r := range api.Requests() {
		if strings.HasPrefix(r.Path, "/blob/") && r.Auth != "" {
			t.Errorf("token sent to the blob URL %s", r.Path)
		}
	}
	entries, _ := os.ReadDir(dir)
	if len(entries) != 2 {
		t.Errorf("entries = %v, want the file and out/ without temporary files", entries)
	}
}

func TestDocumentDownloadFailureLeavesNoFile(t *testing.T) {
	api := documentAPI(t)
	detail := fileDocumentJSON("Offerte", "offerte.pdf", "null", `,"fileUrl":"`+api.URL()+`/blob/f.pdf?sig=x"`)
	api.Respond("GET "+documentURL, http.StatusOK, `{"data":`+detail+`}`)
	api.Respond("GET /blob/f.pdf", http.StatusForbidden, "denied")
	dir := t.TempDir()
	t.Chdir(dir)
	_, _, err := runCLI(t, "", "document", "download", idDocument)
	if err == nil || strings.Contains(err.Error(), "sig=") {
		t.Fatalf("err = %v", err)
	}
	if entries, _ := os.ReadDir(dir); len(entries) != 0 {
		t.Errorf("entries = %v", entries)
	}
}
