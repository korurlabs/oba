package documentfolder

import (
	"errors"
	"fmt"
	"net/http"
	"strings"
	"unicode/utf16"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// maxNameLength is the longest folder name the API stores, counted as Java counts a String's
// length (UTF-16 code units), so that a name the CLI accepts is never refused for its length.
const maxNameLength = 100

// ParseID checks a folder id argument before any request: folders are named by their exact id
// only, so that a write never lands on a folder that merely shares a name.
func ParseID(arg string) (string, error) {
	id := strings.TrimSpace(arg)
	if !userinput.IsID(id) {
		return "", fmt.Errorf("invalid document folder ID %q: use the ID that 'oba document folder list' prints", arg)
	}
	return id, nil
}

// CheckName trims a folder name and refuses, before any request, what the API refuses: an
// empty name, one over 100 characters, or one with a slash or backslash, which would read as a
// path in a breadcrumb.
func CheckName(name string) (string, error) {
	trimmed := strings.TrimSpace(name)
	if trimmed == "" {
		return "", errors.New("the folder name must not be empty")
	}
	if len(utf16.Encode([]rune(trimmed))) > maxNameLength {
		return "", fmt.Errorf("the folder name is longer than %d characters", maxNameLength)
	}
	if strings.ContainsAny(trimmed, `/\`) {
		return "", errors.New(`the folder name must not contain / or \`)
	}
	return trimmed, nil
}

// Label names a folder in command output by its name and id.
func Label(f client.DocumentFolder) string {
	if f.Name == "" {
		return f.ID
	}
	return fmt.Sprintf("%q (%s)", guardrail.OneLine(f.Name), f.ID)
}

// createRequest checks the name and the parent, the root when parent is empty, and builds the
// POST body, before any call.
func createRequest(name, parent string) (client.DocumentFolderCreateRequest, error) {
	trimmed, err := CheckName(name)
	if err != nil {
		return client.DocumentFolderCreateRequest{}, err
	}
	req := client.DocumentFolderCreateRequest{Name: trimmed}
	if strings.TrimSpace(parent) != "" {
		id, err := ParseID(parent)
		if err != nil {
			return client.DocumentFolderCreateRequest{}, fmt.Errorf("--parent: %w", err)
		}
		req.ParentID = &id
	}
	return req, nil
}

// CheckCreate refuses an invalid name or parent without a call.
func CheckCreate(name, parent string) error {
	_, err := createRequest(name, parent)
	return err
}

// Create makes a folder named name under parent, the root when parent is empty.
func Create(c *client.Client, name, parent string) (client.DocumentFolder, error) {
	req, err := createRequest(name, parent)
	if err != nil {
		return client.DocumentFolder{}, err
	}
	return c.CreateDocumentFolder(req)
}

// Rename gives folder id the name name, checked before the call.
func Rename(c *client.Client, id, name string) (client.DocumentFolder, error) {
	trimmed, err := CheckName(name)
	if err != nil {
		return client.DocumentFolder{}, err
	}
	return c.RenameDocumentFolder(id, trimmed)
}

// Delete deletes folder id; the API refuses one that still holds a subfolder or a document.
func Delete(c *client.Client, id string) error {
	return c.DeleteDocumentFolder(id)
}

// Find reads folder id from the organization's folder list, which is the only read the API
// offers. Ids are compared with case ignored, since ParseID accepts an upper-case id that the API
// would accept too. The lookup stays out of --json, and a missing id answers 404 as the API would.
func Find(c *client.Client, id string) (client.DocumentFolder, error) {
	folders, err := c.Unrecorded().ListDocumentFolders()
	if err != nil {
		return client.DocumentFolder{}, err
	}
	for _, f := range folders {
		if strings.EqualFold(f.ID, id) {
			return f, nil
		}
	}
	return client.DocumentFolder{}, &client.APIError{
		Status:  http.StatusNotFound,
		Code:    client.CodeDocumentFolderNotFound,
		Message: fmt.Sprintf("document folder %s not found in this organization", id),
	}
}
