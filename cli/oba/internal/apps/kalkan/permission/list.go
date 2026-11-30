package permission

import (
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// List reads the live grants of root.
func List(c *client.Client, root client.KalkanPageListItem) ([]client.KalkanPermission, error) {
	return c.ListKalkanPermissions(root.ID)
}

// FindUserGrant returns the grant of userID among grants, and whether there is one.
func FindUserGrant(grants []client.KalkanPermission, userID string) (client.KalkanPermission, bool) {
	for _, grant := range grants {
		if grant.UserID == userID {
			return grant, true
		}
	}
	return client.KalkanPermission{}, false
}

// requests turns the live grants into the list a replace sends, keeping each subject and level.
func requests(grants []client.KalkanPermission) []client.KalkanPermissionRequest {
	out := make([]client.KalkanPermissionRequest, 0, len(grants))
	for _, grant := range grants {
		out = append(out, client.KalkanPermissionRequest{UserID: grant.UserID, GroupID: grant.GroupID, Level: grant.Level})
	}
	return out
}
