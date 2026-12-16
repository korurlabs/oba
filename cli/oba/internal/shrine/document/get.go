package document

import (
	"fmt"
	"io"
	"strconv"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/shrine/documentfolder"
)

// PrintDetails writes one document, one field per line: what every document has, then the HTML
// fields or the stored file's name, type and size. The signed URLs are left out: they expire
// soon, and 'oba document download' fetches them itself.
func PrintDetails(out io.Writer, d client.Document) {
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-14s %s\n", label, value)
	}
	line("Title:", orDash(d.Title))
	line("ID:", d.ID)
	line("Kind:", orDash(d.Kind))
	line("Folder:", documentfolder.Place(d.FolderID))
	if d.Kind == client.DocumentKindFile {
		line("File:", orDash(deref(d.FileName)))
		line("Content Type:", orDash(deref(d.ContentType)))
		line("Size:", FormatSize(d.FileSize))
	} else {
		line("Type:", orDash(d.Type))
		line("Language:", orDash(d.Language))
		line("Relation:", orDash(deref(d.RelationName)))
		line("Legal Entity:", orDash(deref(d.LegalEntityShortName)))
		line("Ready:", yesNo(d.Ready))
		line("Sent:", strconv.Itoa(d.SnapshotCount))
	}
	if d.UpdatedAt != "" {
		line("Updated:", dates.FormatInstant(d.UpdatedAt))
	}
}
