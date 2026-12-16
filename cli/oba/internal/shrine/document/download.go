package document

import (
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/docfile"
)

// Download writes document id to output, downloaded from its signed URL: the stored file of a
// FILE document, by default under its original name, or the HTML of any other document, by
// default <title>.html, in the current directory. An existing file is replaced only with
// overwrite. It returns the path written.
func Download(c *client.Client, id, output string, overwrite bool) (string, error) {
	d, err := c.GetDocument(id)
	if err != nil {
		return "", err
	}
	if d.Kind == client.DocumentKindFile {
		return downloadFile(d, output, overwrite)
	}
	html, err := docfile.DownloadHTML(d.HTMLURL, "document "+d.ID, "oba document upload "+d.ID+" <file.html>")
	if err != nil {
		return "", err
	}
	path := docfile.HTMLPath(output, d.Title, d.ID)
	if err := docfile.WriteFile(path, html, overwrite); err != nil {
		return "", err
	}
	return path, nil
}
