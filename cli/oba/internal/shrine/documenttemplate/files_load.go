package documenttemplate

import (
	"context"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/docfile"
)

// loadFiles reads the .html file of a template of type docType for upload. A SIGNATURE goes into
// a mail and is never printed, so it is sent without a PDF and needs no WeasyPrint; every other
// type is rendered to PDF.
func loadFiles(ctx context.Context, docType, file string) (client.DocumentFiles, error) {
	if IsSignature(docType) {
		return docfile.LoadHTML(file, "a signature template")
	}
	return docfile.Load(ctx, file, "a document template")
}

// IsSignature reports whether a template of type docType is a mail signature, which has no PDF.
func IsSignature(docType string) bool {
	return docType == client.DocumentTypeSignature
}
