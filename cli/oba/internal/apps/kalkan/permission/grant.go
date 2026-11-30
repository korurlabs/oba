package permission

import (
	"fmt"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// Outcomes of a grant.
const (
	GrantCreated   = "created"
	GrantChanged   = "changed"
	GrantUnchanged = "unchanged"
)

// GrantResult is what a grant did: Previous is the level held before a change, Grant the grant
// after the run.
type GrantResult struct {
	Outcome  string
	Previous string
	Grant    client.KalkanPermission
}

// Grant gives userID level on root, or changes the level the user holds. When the user already
// holds level, nothing is sent, so a script can run it again safely.
func Grant(c *client.Client, root client.KalkanPageListItem, userID, level string) (GrantResult, error) {
	grants, err := List(c, root)
	if err != nil {
		return GrantResult{}, err
	}
	current, held := FindUserGrant(grants, userID)
	if held && current.Level == level {
		return GrantResult{Outcome: GrantUnchanged, Grant: current}, nil
	}
	list := requests(grants)
	result := GrantResult{Outcome: GrantCreated}
	if held {
		result = GrantResult{Outcome: GrantChanged, Previous: current.Level}
		for i := range list {
			if list[i].UserID == userID {
				list[i].Level = level
			}
		}
	} else {
		list = append(list, client.KalkanPermissionRequest{UserID: userID, Level: level})
	}
	after, err := c.ReplaceKalkanPermissions(root.ID, list)
	if err != nil {
		return GrantResult{}, err
	}
	grant, found := FindUserGrant(after, userID)
	if !found {
		return GrantResult{}, fmt.Errorf("the API did not list a grant of user %s on %s after the change", userID, root.Path)
	}
	result.Grant = grant
	return result, nil
}
