package documentfolder

import (
	"fmt"
	"io"
	"sort"
	"strconv"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// indent is the extra indentation of a folder's name per level below the root.
const indent = "  "

// List reads every folder of the organization in one call.
func List(c *client.Client) ([]client.DocumentFolder, error) {
	return c.ListDocumentFolders()
}

// TreeRow is one folder of the printed tree with its depth below the root (0 at the root).
type TreeRow struct {
	Folder client.DocumentFolder
	Depth  int
}

// Tree orders the flat folder list as a tree: every folder directly followed by its subfolders,
// siblings by name with case ignored, then by id. A folder whose parent is missing from the list
// is shown at the root, so that no folder is left out.
func Tree(folders []client.DocumentFolder) []TreeRow {
	known := make(map[string]bool, len(folders))
	for _, f := range folders {
		known[f.ID] = true
	}
	children := map[string][]client.DocumentFolder{}
	for _, f := range folders {
		parent := ""
		if f.ParentID != nil && known[*f.ParentID] && *f.ParentID != f.ID {
			parent = *f.ParentID
		}
		children[parent] = append(children[parent], f)
	}
	for _, siblings := range children {
		sort.SliceStable(siblings, func(i, j int) bool {
			a, b := strings.ToLower(siblings[i].Name), strings.ToLower(siblings[j].Name)
			if a != b {
				return a < b
			}
			return siblings[i].ID < siblings[j].ID
		})
	}
	rows := make([]TreeRow, 0, len(folders))
	visited := make(map[string]bool, len(folders))
	var walk func(parent string, depth int)
	walk = func(parent string, depth int) {
		for _, f := range children[parent] {
			if visited[f.ID] {
				continue
			}
			visited[f.ID] = true
			rows = append(rows, TreeRow{Folder: f, Depth: depth})
			walk(f.ID, depth+1)
		}
	}
	walk("", 0)
	// A parent loop never reaches the root; its folders are shown at the root rather than hidden.
	for _, f := range folders {
		if !visited[f.ID] {
			visited[f.ID] = true
			rows = append(rows, TreeRow{Folder: f, Depth: 0})
			walk(f.ID, 1)
		}
	}
	return rows
}

// PrintList writes the folders as an indented tree in one table: NAME (indented per level),
// DOCUMENTS (filed directly in the folder) and ID.
func PrintList(out io.Writer, folders []client.DocumentFolder) error {
	if len(folders) == 0 {
		_, _ = fmt.Fprintln(out, "No document folders.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "NAME\tDOCUMENTS\tID")
	for _, row := range Tree(folders) {
		_, _ = fmt.Fprintf(w, "%s%s\t%s\t%s\n", strings.Repeat(indent, row.Depth), orDash(row.Folder.Name),
			strconv.FormatInt(row.Folder.DocumentCount, 10), orDash(row.Folder.ID))
	}
	return w.Flush()
}
