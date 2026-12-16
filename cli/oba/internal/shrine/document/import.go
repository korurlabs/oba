package document

import (
	"errors"
	"fmt"
	"io"
	"io/fs"
	"net/url"
	"os"
	"path/filepath"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/shrine/documentfolder"
)

// osJunk are the files an operating system leaves in a directory for itself. They are no part of
// a library, so an import skips them; every other file and directory is copied, hidden or not.
var osJunk = map[string]bool{".DS_Store": true, "Thumbs.db": true, "desktop.ini": true}

// errSymlink names a symbolic link an import met in the tree.
var errSymlink = errors.New("is a symbolic link")

// ImportResult counts what an import did, or would do in a dry run, and names every path that
// failed.
type ImportResult struct {
	FoldersCreated int
	Uploaded       int
	Skipped        int
	Failed         []string
}

// importer walks one local tree into the document library.
type importer struct {
	c       *client.Client
	out     io.Writer
	dryRun  bool
	folders []client.DocumentFolder
	result  ImportResult
}

// Import copies the tree under dir into the folder folder names, the root when empty: every
// directory becomes the folder of that name under its parent, reused when one exists (names
// compared with case ignored, as the API keeps them unique), and every file becomes a FILE
// document titled after it, skipped when its folder already holds a document with that title.
// Directories and files are walked in name order. A symbolic link is never followed: it counts
// as a failed path. A failed path is counted and the walk goes on;
// only an expired session stops it, since every later call would fail the same way. A dry run
// reads but creates and uploads nothing.
func Import(c *client.Client, dir, folder string, dryRun bool, out io.Writer) (ImportResult, error) {
	parentID, err := ParseFolder(folder)
	if err != nil {
		return ImportResult{}, err
	}
	info, err := os.Stat(dir)
	if err != nil {
		return ImportResult{}, fmt.Errorf("failed to read %s: %w", dir, err)
	}
	if !info.IsDir() {
		return ImportResult{}, fmt.Errorf("%s is not a directory", dir)
	}
	if parentID != nil {
		// An upper-case id is the same folder; the walk compares parents as the API stores them.
		target, err := documentfolder.Find(c, *parentID)
		if err != nil {
			return ImportResult{}, err
		}
		parentID = &target.ID
	}
	folders, err := c.Unrecorded().ListDocumentFolders()
	if err != nil {
		return ImportResult{}, err
	}
	im := &importer{c: c, out: out, dryRun: dryRun, folders: folders}
	err = im.walk(dir, parentID, true)
	return im.result, err
}

// walk imports the entries of dir into the folder parentID, the root when nil. stored is false
// in a dry run below a folder that does not exist yet, which then holds nothing to compare.
func (im *importer) walk(dir string, parentID *string, stored bool) error {
	entries, err := os.ReadDir(dir)
	if err != nil {
		return im.fail(dir, err)
	}
	titles := map[string]bool{}
	if stored {
		if titles, err = im.titles(parentID); err != nil {
			return im.fail(dir, err)
		}
	}
	for _, e := range entries {
		path := filepath.Join(dir, e.Name())
		// A link may point out of the tree, and the upload would follow it and send a file the
		// user never chose, so a link is refused rather than followed, whatever it points to.
		if e.Type()&fs.ModeSymlink != 0 {
			err = im.fail(path, errSymlink)
		} else if e.IsDir() {
			err = im.folder(path, e.Name(), parentID, stored)
		} else if !osJunk[e.Name()] {
			err = im.file(path, e.Name(), parentID, titles)
		}
		if err != nil {
			return err
		}
	}
	return nil
}

// folder finds or creates the folder of directory path under parentID and walks into it.
func (im *importer) folder(path, name string, parentID *string, stored bool) error {
	trimmed, err := documentfolder.CheckName(name)
	if err != nil {
		return im.fail(path, err)
	}
	if stored {
		if id, ok := im.child(parentID, trimmed); ok {
			return im.walk(path, &id, true)
		}
	}
	if im.dryRun {
		im.result.FoldersCreated++
		_, _ = fmt.Fprintf(im.out, "Would create folder %s\n", path)
		return im.walk(path, nil, false)
	}
	created, err := im.c.CreateDocumentFolder(client.DocumentFolderCreateRequest{Name: trimmed, ParentID: parentID})
	if err != nil {
		return im.fail(path, err)
	}
	im.folders = append(im.folders, created)
	im.result.FoldersCreated++
	_, _ = fmt.Fprintf(im.out, "Created folder %s\n", path)
	return im.walk(path, &created.ID, true)
}

// file uploads path into parentID unless a document there already has its title.
func (im *importer) file(path, name string, parentID *string, titles map[string]bool) error {
	if titles[strings.TrimSpace(name)] {
		im.result.Skipped++
		_, _ = fmt.Fprintf(im.out, "Skipped %s: a document with that title exists\n", path)
		return nil
	}
	if im.dryRun {
		im.result.Uploaded++
		_, _ = fmt.Fprintf(im.out, "Would upload %s\n", path)
		return nil
	}
	if _, err := im.c.UploadDocumentFile(path, parentID, ""); err != nil {
		return im.fail(path, err)
	}
	im.result.Uploaded++
	_, _ = fmt.Fprintf(im.out, "Uploaded %s\n", path)
	return nil
}

// child is the id of the folder named name under parentID, case ignored.
func (im *importer) child(parentID *string, name string) (string, bool) {
	for _, f := range im.folders {
		sameParent := (f.ParentID == nil && parentID == nil) ||
			(f.ParentID != nil && parentID != nil && strings.EqualFold(*f.ParentID, *parentID))
		if sameParent && strings.EqualFold(f.Name, name) {
			return f.ID, true
		}
	}
	return "", false
}

// titles reads the titles of the documents filed directly in parentID, the root when nil.
func (im *importer) titles(parentID *string) (map[string]bool, error) {
	query := url.Values{}
	if parentID == nil {
		query.Set("rootOnly", "true")
	} else {
		query.Set("folderId", *parentID)
	}
	documents, err := im.c.Unrecorded().ListDocuments(query)
	if err != nil {
		return nil, err
	}
	titles := make(map[string]bool, len(documents))
	for _, d := range documents {
		titles[d.Title] = true
	}
	return titles, nil
}

// fail counts path as failed and names it with err on the output, then lets the walk go on; an
// expired session ends it instead.
func (im *importer) fail(path string, err error) error {
	if errors.Is(err, client.ErrSessionExpired) {
		return err
	}
	im.result.Failed = append(im.result.Failed, path)
	_, _ = fmt.Fprintf(im.out, "Failed %s: %v\n", path, err)
	return nil
}

// PrintSummary writes the counts of an import and the failed paths.
func PrintSummary(out io.Writer, r ImportResult, dryRun bool) {
	prefix := ""
	if dryRun {
		prefix = "Dry run, nothing changed. "
	}
	_, _ = fmt.Fprintf(out, "%sFolders created: %d. Files uploaded: %d. Skipped: %d. Failed: %d.\n", prefix,
		r.FoldersCreated, r.Uploaded, r.Skipped, len(r.Failed))
	for _, path := range r.Failed {
		_, _ = fmt.Fprintf(out, "  failed: %s\n", path)
	}
}
