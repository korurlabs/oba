package permission

import (
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// RootSlug normalizes raw as a page path and refuses one below a root before any call, since
// only a root page carries grants and the API would answer a subpage with a 422.
func RootSlug(raw string) (string, error) {
	path, err := client.NormalizeKalkanPagePath(raw)
	if err != nil {
		return "", err
	}
	if strings.Contains(path, "/") {
		root, _, _ := strings.Cut(path, "/")
		return "", fmt.Errorf("%s is not a root page: grants are set on the root %s and reach every page below it", path, root)
	}
	return path, nil
}

// ResolveRoot finds the root page slug names in the tree of pages the caller can see; a root the
// caller cannot see is a 404 APIError.
func ResolveRoot(c *client.Client, slug string) (client.KalkanPageListItem, error) {
	return c.FindKalkanPage(slug)
}
