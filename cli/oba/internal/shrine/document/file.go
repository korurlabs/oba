package document

import (
	"errors"
	"fmt"
	"io/fs"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"unicode"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/shrine/documentfolder"
)

// ParseFolder checks an optional --folder value before any call: empty or root files at the
// root (nil), anything else must be an exact folder id.
func ParseFolder(folder string) (*string, error) {
	if strings.TrimSpace(folder) == "" {
		return nil, nil
	}
	return documentfolder.ParseTarget("--folder", folder)
}

// UploadFile stores a local file of any kind as a new FILE document in the folder folder names,
// the root when empty, titled title or after the file.
func UploadFile(c *client.Client, path, folder, title string) (client.Document, error) {
	folderID, err := ParseFolder(folder)
	if err != nil {
		return client.Document{}, err
	}
	return c.UploadDocumentFile(path, folderID, strings.TrimSpace(title))
}

// downloadFile streams the stored file of FILE document d to output, or to its original file
// name in the current directory. It writes to a temporary file next to the target and renames it
// when complete, so that a broken download never leaves a partial file under the real name.
func downloadFile(d client.Document, output string, overwrite bool) (string, error) {
	if d.FileURL == nil || *d.FileURL == "" {
		return "", fmt.Errorf("document %s has no stored file", d.ID)
	}
	path := output
	if path == "" {
		path = localFileName(deref(d.FileName), d.ID)
	}
	if !overwrite {
		if _, err := os.Stat(path); err == nil {
			return "", fmt.Errorf("%s exists; pass --force to overwrite it", path)
		} else if !errors.Is(err, fs.ErrNotExist) {
			return "", fmt.Errorf("failed to check %s: %w", path, err)
		}
	}
	dir := filepath.Dir(path)
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return "", fmt.Errorf("failed to create %s: %w", dir, err)
	}
	tmp, err := os.CreateTemp(dir, ".oba-download-*")
	if err != nil {
		return "", fmt.Errorf("failed to write %s: %w", path, err)
	}
	defer func() { _ = os.Remove(tmp.Name()) }()
	if err := client.DownloadTo(*d.FileURL, tmp); err != nil {
		_ = tmp.Close()
		return "", fmt.Errorf("failed to download the file of document %s: %w", d.ID, err)
	}
	if err := tmp.Close(); err != nil {
		return "", fmt.Errorf("failed to write %s: %w", path, err)
	}
	if err := os.Rename(tmp.Name(), path); err != nil {
		return "", fmt.Errorf("failed to write %s: %w", path, err)
	}
	return path, nil
}

// localFileName keeps the stored file's original name, which the API stores as any text, but
// makes it a plain name in the current directory: path separators and control characters become
// '-' and leading dots and spaces are dropped, so that it can neither leave the directory nor
// hide the file. fallback names it when nothing is left.
func localFileName(name, fallback string) string {
	cleaned := strings.Map(func(r rune) rune {
		if r == '/' || r == '\\' || unicode.IsControl(r) {
			return '-'
		}
		return r
	}, name)
	cleaned = strings.TrimLeft(strings.TrimSpace(cleaned), ". ")
	if cleaned == "" {
		return fallback
	}
	return cleaned
}

// FormatSize writes a byte count for a table: bytes below 1 KiB, else KB, MB or GB with one
// decimal, base 1024.
func FormatSize(size *int64) string {
	if size == nil {
		return "-"
	}
	n := float64(*size)
	if *size < 1024 {
		return strconv.FormatInt(*size, 10) + " B"
	}
	for _, unit := range []string{"KB", "MB"} {
		n /= 1024
		if n < 1024 {
			return strconv.FormatFloat(n, 'f', 1, 64) + " " + unit
		}
	}
	return strconv.FormatFloat(n/1024, 'f', 1, 64) + " GB"
}
