package client

// documentFoldersPath is the API path of the organization's document folders.
const documentFoldersPath = "/document-folders"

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
