package permission

import (
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// Revoke sends the grants of root without the one of userID; the API keeps the revoked grant on
// record. It returns the live grants after the change.
func Revoke(c *client.Client, root client.KalkanPageListItem, grants []client.KalkanPermission, userID string) ([]client.KalkanPermission, error) {
	list := make([]client.KalkanPermissionRequest, 0, len(grants))
	for _, request := range requests(grants) {
		if request.UserID != userID {
			list = append(list, request)
		}
	}
	return c.ReplaceKalkanPermissions(root.ID, list)
}
