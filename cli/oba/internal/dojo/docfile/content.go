package docfile

import (
	"context"
	"fmt"
	"os"
	"path/filepath"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/pdf"
)

// Load reads the .html file of a document or document template and renders it to PDF. what
// names the target in the extension message ("an NDA", "a document"). It checks the extension
// first, so that everything that can fail locally fails before the API is called.
func Load(ctx context.Context, path, what string) (client.DocumentFiles, error) {
	if err := CheckDocumentFile(path, what); err != nil {
		return client.DocumentFiles{}, err
	}
	rendered, err := pdf.RenderFile(ctx, path)
	if err != nil {
		return client.DocumentFiles{}, err
	}
	return client.DocumentFiles{BaseName: BaseName(path), HTML: rendered.HTML, PDF: rendered.PDF}, nil
}

// LoadHTML reads the .html file of a SIGNATURE document template and inlines its local images,
// without a PDF: a signature goes into a mail and is never rendered to paper, so WeasyPrint is
// not needed. The API keeps only its <table id="signature"> and refuses forbidden content.
func LoadHTML(path, what string) (client.DocumentFiles, error) {
	if err := CheckDocumentFile(path, what); err != nil {
		return client.DocumentFiles{}, err
	}
	abs, err := filepath.Abs(path)
	if err != nil {
		return client.DocumentFiles{}, fmt.Errorf("failed to resolve %s: %w", path, err)
	}
	source, err := os.ReadFile(abs)
	if err != nil {
		return client.DocumentFiles{}, fmt.Errorf("failed to read %s: %w", path, err)
	}
	html, err := pdf.InlineImages(source, filepath.Dir(abs))
	if err != nil {
		return client.DocumentFiles{}, err
	}
	return client.DocumentFiles{BaseName: BaseName(path), HTML: html}, nil
}
