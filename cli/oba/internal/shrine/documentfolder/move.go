package documentfolder

import (
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// Root is the keyword that names the root of the document library where a folder id is expected.
// The root is no folder of its own, so it has no id to type.
const Root = "root"

// IsRoot reports whether arg is the root keyword, case and surrounding spaces ignored.
func IsRoot(arg string) bool {
	return strings.EqualFold(strings.TrimSpace(arg), Root)
}

// ParseTarget checks the folder a flag names as the place to put something: the root keyword
// gives nil, anything else must be an exact folder id. An empty value is refused, so that a move
// never lands at the root by a forgotten flag.
func ParseTarget(flag, arg string) (*string, error) {
	if strings.TrimSpace(arg) == "" {
		return nil, fmt.Errorf("%s is required: a folder ID or %s", flag, Root)
	}
	if IsRoot(arg) {
		return nil, nil
	}
	id, err := ParseID(arg)
	if err != nil {
		return nil, fmt.Errorf("%s: %w, or %s", flag, err, Root)
	}
	return &id, nil
}

// Move puts folder id under the folder parent names, or at the root; the API refuses a parent
// inside the folder's own subtree and a name already taken there.
func Move(c *client.Client, id, parent string) (client.DocumentFolder, error) {
	parentID, err := ParseTarget("--parent", parent)
	if err != nil {
		return client.DocumentFolder{}, err
	}
	return c.MoveDocumentFolder(id, parentID)
}

// MoveDocument files document documentID in the folder folder names, or at the root.
func MoveDocument(c *client.Client, documentID, folder string) (client.Document, error) {
	folderID, err := ParseTarget("--folder", folder)
	if err != nil {
		return client.Document{}, err
	}
	return c.MoveDocument(documentID, folderID)
}

// Place names where a folder or document now sits, for command output.
func Place(folderID *string) string {
	if folderID == nil {
		return "the root"
	}
	return "folder " + *folderID
}
