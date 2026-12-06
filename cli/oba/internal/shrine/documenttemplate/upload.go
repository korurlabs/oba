package documenttemplate

import (
	"context"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/docfile"
)

// Upload replaces the files of template id with the .html file: the HTML and the PDF rendered
// from it, or for a SIGNATURE template the HTML only. The extension is checked first, then the
// template is read for its type, and the file is read and rendered before the upload. Documents
// already made from the template keep their own files.
func Upload(ctx context.Context, c *client.Client, id, file string) (client.DocumentTemplate, error) {
	if err := docfile.CheckDocumentFile(file, "a document template"); err != nil {
		return client.DocumentTemplate{}, err
	}
	t, err := c.GetDocumentTemplate(id)
	if err != nil {
		return client.DocumentTemplate{}, err
	}
	files, err := loadFiles(ctx, t.Type, file)
	if err != nil {
		return client.DocumentTemplate{}, err
	}
	return c.ReplaceDocumentTemplateFiles(id, files)
}
