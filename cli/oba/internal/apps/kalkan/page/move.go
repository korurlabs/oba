package page

import (
	"errors"
	"fmt"
	"net/http"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// ErrMoveNeedsTarget is a move that names neither a new parent nor a position among the roots.
var ErrMoveNeedsTarget = errors.New("pass --to <parent-path> to move the page, or --position <n> to reorder a root page")

// Move moves the page at path, with every page below it, under the page at to: at position, or
// last among the target's live children when position is nil. With to empty it reorders a root
// page among the roots, and position is then required. The tree and the version are read out of
// --json, so that the moved page is the result.
func Move(c *client.Client, path, to string, position *int) (client.KalkanPageDetail, error) {
	if to == "" && position == nil {
		return client.KalkanPageDetail{}, ErrMoveNeedsTarget
	}
	lookup := c.Unrecorded()
	tree, err := lookup.ListKalkanPages()
	if err != nil {
		return client.KalkanPageDetail{}, err
	}
	moved, err := pageAt(tree, path)
	if err != nil {
		return client.KalkanPageDetail{}, err
	}
	in := client.KalkanPageMove{}
	if to != "" {
		target, err := pageAt(tree, to)
		if err != nil {
			return client.KalkanPageDetail{}, err
		}
		in.ParentID = &target.ID
		in.Position = nextPosition(tree, target.ID, moved.ID)
	}
	if position != nil {
		in.Position = *position
	}
	detail, err := lookup.GetKalkanPage(moved.ID)
	if err != nil {
		return client.KalkanPageDetail{}, err
	}
	in.Version = detail.Version
	return c.MoveKalkanPage(moved.ID, in)
}

// pageAt finds path in a tree already read, with the 404 FindKalkanPage gives, so that one move
// reads the tree once for both of its paths.
func pageAt(tree []client.KalkanPageListItem, path string) (client.KalkanPageListItem, error) {
	for _, item := range tree {
		if item.Path == path {
			return item, nil
		}
	}
	return client.KalkanPageListItem{}, &client.APIError{
		Status:  http.StatusNotFound,
		Code:    client.CodeKalkanPageNotFound,
		Message: fmt.Sprintf("No page at %s, or you have no access to it.", path),
	}
}

// nextPosition is one past the highest position among the live children of parentID other than
// the page being moved, or 0 when there are none: the position that puts the moved page last.
// Positions are sort keys that deletes and moves leave with gaps, so a count of the children
// could tie with the last sibling instead of following it.
func nextPosition(tree []client.KalkanPageListItem, parentID, movedID string) int {
	next := 0
	for _, item := range tree {
		if item.ParentID == parentID && item.ID != movedID && item.Position >= next {
			next = item.Position + 1
		}
	}
	return next
}
