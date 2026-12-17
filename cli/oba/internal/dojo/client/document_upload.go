package client

import (
	"bytes"
	"fmt"
	"io"
	"mime/multipart"
	"net/http"
	"net/textproto"
	"os"
	"path/filepath"
	"time"
)

const (
	// DocumentKindFile is the kind of a document that is one stored file rather than HTML with
	// its PDF.
	DocumentKindFile = "FILE"

	// MaxDocumentFileBytes is the largest file the API stores as a document.
	MaxDocumentFileBytes = 250 * 1024 * 1024

	// fileTransferTimeout bounds one upload or download of a document file, which may take
	// minutes at the largest size where an API call takes seconds.
	fileTransferTimeout = 30 * time.Minute
)

// UploadDocumentFile stores the file at path as a new FILE document in folderID, the root when
// nil, titled title, or after the file when title is empty. The file is streamed from disk, so a
// large file is never held in memory, and it is opened again for a retry.
func (c *Client) UploadDocumentFile(path string, folderID *string, title string) (Document, error) {
	info, err := os.Stat(path)
	if err != nil {
		return Document{}, fmt.Errorf("failed to read %s: %w", path, err)
	}
	if !info.Mode().IsRegular() {
		return Document{}, fmt.Errorf("%s is not a regular file", path)
	}
	if info.Size() > MaxDocumentFileBytes {
		return Document{}, fmt.Errorf("%s is larger than %d MiB, the most a document can hold", path, MaxDocumentFileBytes>>20)
	}
	head, tail, contentType, err := fileEnvelope(filepath.Base(path), folderID, title)
	if err != nil {
		return Document{}, err
	}
	open := func() (io.ReadCloser, int64, error) {
		f, err := os.Open(path)
		if err != nil {
			return nil, 0, fmt.Errorf("failed to read %s: %w", path, err)
		}
		body := io.MultiReader(bytes.NewReader(head), f, bytes.NewReader(tail))
		return struct {
			io.Reader
			io.Closer
		}{body, f}, int64(len(head)) + info.Size() + int64(len(tail)), nil
	}
	hc := &http.Client{Timeout: fileTransferTimeout, Transport: c.httpClient.Transport}
	body, err := c.exchangeWith(hc, http.MethodPost, documentsPath+"/files", open, contentType, true)
	if err != nil {
		return Document{}, err
	}
	c.record(http.MethodPost, body)
	created, err := parseData[Document](body, "the uploaded document")
	if err != nil {
		return Document{}, fmt.Errorf("the file was uploaded, but the response could not be read: %w", err)
	}
	return created, nil
}

// fileEnvelope builds the multipart body around the file's bytes: head holds the folderId and
// title fields and the headers of the file part, tail closes the body. The API derives the
// stored content type from the file name, so the part is sent as plain bytes.
func fileEnvelope(fileName string, folderID *string, title string) ([]byte, []byte, string, error) {
	var buf bytes.Buffer
	w := multipart.NewWriter(&buf)
	if folderID != nil {
		if err := w.WriteField("folderId", *folderID); err != nil {
			return nil, nil, "", fmt.Errorf("failed to build the folderId part: %w", err)
		}
	}
	if title != "" {
		if err := w.WriteField("title", title); err != nil {
			return nil, nil, "", fmt.Errorf("failed to build the title part: %w", err)
		}
	}
	header := make(textproto.MIMEHeader)
	header.Set("Content-Disposition", fmt.Sprintf(`form-data; name="file"; filename="%s"`, escapeQuotes(fileName)))
	header.Set("Content-Type", "application/octet-stream")
	if _, err := w.CreatePart(header); err != nil {
		return nil, nil, "", fmt.Errorf("failed to build the file part: %w", err)
	}
	head := bytes.Clone(buf.Bytes())
	buf.Reset()
	if err := w.Close(); err != nil {
		return nil, nil, "", fmt.Errorf("failed to finish the multipart body: %w", err)
	}
	return head, bytes.Clone(buf.Bytes()), w.FormDataContentType(), nil
}
