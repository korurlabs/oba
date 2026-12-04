package client

// The multipart part names and media types of a files upload of a document or document template
// (PUT .../files).
const (
	PartHTML        = "html"
	PartPDF         = "pdf"
	ContentTypeHTML = "text/html; charset=utf-8"
	ContentTypePDF  = "application/pdf"
)

// DocumentFiles is the HTML of a document or document template and the PDF rendered from it,
// uploaded together so that the two never disagree. A SIGNATURE template has no PDF: its HTML
// goes into a mail, never onto paper, so PDF is nil and the upload sends the HTML part only.
type DocumentFiles struct {
	// BaseName names the uploaded files: BaseName.html and BaseName.pdf.
	BaseName string
	HTML     []byte
	PDF      []byte
}

func (f DocumentFiles) parts() []Part {
	parts := []Part{{Name: PartHTML, FileName: f.BaseName + ".html", ContentType: ContentTypeHTML, Data: f.HTML}}
	if f.PDF != nil {
		parts = append(parts, Part{Name: PartPDF, FileName: f.BaseName + ".pdf", ContentType: ContentTypePDF, Data: f.PDF})
	}
	return parts
}
