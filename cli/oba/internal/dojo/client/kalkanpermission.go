package client

// Levels on a Kalkan root page, lowest first; each includes the ones before it.
const (
	KalkanLevelView   = "VIEW"
	KalkanLevelEdit   = "EDIT"
	KalkanLevelManage = "MANAGE"
)

// KalkanLevels are the levels in the order the API ranks them.
var KalkanLevels = []string{KalkanLevelView, KalkanLevelEdit, KalkanLevelManage}

// KalkanPermission is a live grant of a level on a root page. A grant holds either UserID or,
// once organization groups exist, GroupID.
type KalkanPermission struct {
	ID          string `json:"id"`
	UserID      string `json:"userId,omitempty"`
	GroupID     string `json:"groupId,omitempty"`
	DisplayName string `json:"displayName"`
	Level       string `json:"level"`
}

// KalkanPermissionRequest is one grant of the complete list a replace sends.
type KalkanPermissionRequest struct {
	UserID  string `json:"userId,omitempty"`
	GroupID string `json:"groupId,omitempty"`
	Level   string `json:"level"`
}

// ListKalkanPermissions reads the live grants of root page rootID.
func (c *Client) ListKalkanPermissions(rootID string) ([]KalkanPermission, error) {
	body, err := c.Get(kalkanPermissionsPath(rootID))
	if err != nil {
		return nil, err
	}
	return parseData[[]KalkanPermission](body, "the grants of Kalkan page "+rootID)
}

// ReplaceKalkanPermissions makes grants the complete list of root page rootID and returns the
// live grants after the change. The API keeps a grant listed with its current level, and revokes
// a missing one or one whose level changed, keeping it on record.
func (c *Client) ReplaceKalkanPermissions(rootID string, grants []KalkanPermissionRequest) ([]KalkanPermission, error) {
	if grants == nil {
		// An empty list revokes every grant; null would be a malformed body.
		grants = []KalkanPermissionRequest{}
	}
	body, err := c.Put(kalkanPermissionsPath(rootID), grants)
	if err != nil {
		return nil, err
	}
	return parseData[[]KalkanPermission](body, "the grants of Kalkan page "+rootID)
}

func kalkanPermissionsPath(rootID string) string {
	return kalkanPagePath(rootID) + "/permissions"
}
