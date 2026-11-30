package settings

import (
	"encoding/json"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// Get reads the settings app keeps for the client's organization.
func Get(c *client.Client, app App) (map[string]json.RawMessage, error) {
	return c.GetAppSettings(app.Path)
}
