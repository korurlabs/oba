package client

import (
	"fmt"
	"net/url"
)

// documentFoldersPath is the API path of the organization's document folders.
const documentFoldersPath = "/document-folders"

// CodeDocumentFolderNotFound is a folder that is missing or belongs to another organization.
const CodeDocumentFolderNotFound = "DOC_NOT_003"

// DocumentFolder is one folder of the organization's document library, as
// DocumentFolderResponse returns it. A nil ParentID puts the folder at the root; DocumentCount
// counts the documents filed directly in it, not those of its subfolders.
type DocumentFolder struct {
	ID            string          `json:"id"`
	ParentID      *string         `json:"parentId"`
	Name          string          `json:"name"`
	DocumentCount int64           `json:"documentCount"`
	UpdatedBy     *DocumentAuthor `json:"updatedBy"`
	UpdatedAt     string          `json:"updatedAt"`
}

// ListDocumentFolders reads every folder of the organization. The API answers with one flat,
// unpaged list ordered by name; the tree is built from ParentID.
func (c *Client) ListDocumentFolders() ([]DocumentFolder, error) {
	body, err := c.Get(documentFoldersPath)
	if err != nil {
		return nil, err
	}
	return parseData[[]DocumentFolder](body, "the document folders")
}

// DocumentFolderCreateRequest is the body of POST /document-folders. A nil ParentID creates the
// folder at the root.
type DocumentFolderCreateRequest struct {
	Name     string  `json:"name"`
	ParentID *string `json:"parentId"`
}

// documentFolderRenameRequest is the body of PUT /document-folders/{folderId}.
type documentFolderRenameRequest struct {
	Name string `json:"name"`
}

func documentFolderPath(id string) string {
	return documentFoldersPath + "/" + url.PathEscape(id)
}

// CreateDocumentFolder creates a folder and returns it as stored, its name trimmed.
func (c *Client) CreateDocumentFolder(req DocumentFolderCreateRequest) (DocumentFolder, error) {
	body, err := c.Post(documentFoldersPath, req)
	if err != nil {
		return DocumentFolder{}, err
	}
	created, err := parseData[DocumentFolder](body, "the created document folder")
	if err != nil {
		return DocumentFolder{}, fmt.Errorf("the document folder was created, but the response could not be read: %w", err)
	}
	return created, nil
}

// RenameDocumentFolder gives folder id a new name and returns it as stored; its parent stays.
func (c *Client) RenameDocumentFolder(id, name string) (DocumentFolder, error) {
	body, err := c.Put(documentFolderPath(id), documentFolderRenameRequest{Name: name})
	if err != nil {
		return DocumentFolder{}, err
	}
	renamed, err := parseData[DocumentFolder](body, "the renamed document folder")
	if err != nil {
		return DocumentFolder{}, fmt.Errorf("document folder %s was renamed, but the response could not be read: %w", id, err)
	}
	return renamed, nil
}

// DeleteDocumentFolder deletes folder id. The API refuses a folder that still holds a subfolder
// or a document.
func (c *Client) DeleteDocumentFolder(id string) error {
	_, err := c.Delete(documentFolderPath(id))
	return err
}

// documentFolderMoveRequest is the body of PATCH /document-folders/{folderId}/parent; a nil
// ParentID moves the folder to the root.
type documentFolderMoveRequest struct {
	ParentID *string `json:"parentId"`
}

// MoveDocumentFolder puts folder id under parentID, the root when nil, and returns it as stored.
// The API refuses a parent inside the folder's own subtree.
func (c *Client) MoveDocumentFolder(id string, parentID *string) (DocumentFolder, error) {
	body, err := c.Patch(documentFolderPath(id)+"/parent", documentFolderMoveRequest{ParentID: parentID})
	if err != nil {
		return DocumentFolder{}, err
	}
	moved, err := parseData[DocumentFolder](body, "the moved document folder")
	if err != nil {
		return DocumentFolder{}, fmt.Errorf("document folder %s was moved, but the response could not be read: %w", id, err)
	}
	return moved, nil
}

// documentFolderAssignRequest is the body of PATCH /documents/{documentId}/folder; a nil
// FolderID files the document at the root.
type documentFolderAssignRequest struct {
	FolderID *string `json:"folderId"`
}

// MoveDocument files document documentID in folderID, the root when nil, and returns the
// document as stored.
func (c *Client) MoveDocument(documentID string, folderID *string) (Document, error) {
	body, err := c.Patch(documentPath(documentID)+"/folder", documentFolderAssignRequest{FolderID: folderID})
	if err != nil {
		return Document{}, err
	}
	moved, err := parseData[Document](body, "document "+documentID)
	if err != nil {
		return Document{}, fmt.Errorf("document %s was moved, but the response could not be read: %w", documentID, err)
	}
	return moved, nil
}
