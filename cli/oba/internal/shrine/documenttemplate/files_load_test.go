package documenttemplate

import (
	"context"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

func TestLoadFilesSignatureHasNoPDF(t *testing.T) {
	clitest.NoWeasyPrint(t)
	dir := t.TempDir()
	path := filepath.Join(dir, "signature_nl.html")
	if err := os.WriteFile(path, []byte(`<table id="signature"><tr><td>Jan</td></tr></table>`), 0o600); err != nil {
		t.Fatal(err)
	}
	files, err := loadFiles(context.Background(), "SIGNATURE", path)
	if err != nil {
		t.Fatal(err)
	}
	if files.PDF != nil || files.BaseName != "signature_nl" || !strings.Contains(string(files.HTML), `id="signature"`) {
		t.Errorf("files = %+v", files)
	}
}

func TestLoadFilesRefusesMarkdownSignature(t *testing.T) {
	_, err := loadFiles(context.Background(), "SIGNATURE", "signature.md")
	if err == nil || !strings.Contains(err.Error(), "a signature template is an .html file") {
		t.Fatalf("err = %v", err)
	}
}

func TestLoadFilesOtherTypeNeedsWeasyPrint(t *testing.T) {
	clitest.NoWeasyPrint(t)
	dir := t.TempDir()
	path := filepath.Join(dir, "nda.html")
	if err := os.WriteFile(path, []byte(`<p>NDA</p>`), 0o600); err != nil {
		t.Fatal(err)
	}
	if _, err := loadFiles(context.Background(), "NDA", path); err == nil || !strings.Contains(err.Error(), "weasyprint") {
		t.Fatalf("err = %v", err)
	}
}
