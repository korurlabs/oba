package client

import (
	"encoding/json"
	"fmt"
)

// GetAppSettings reads the settings an app keeps for the client's organization at path, such as
// /kazan/vulnerability-settings. The organization comes from the header, never from the path.
// Every property is kept as the API sent it, so that an update writes back the unchanged ones
// byte for byte.
func (c *Client) GetAppSettings(path string) (map[string]json.RawMessage, error) {
	body, err := c.Get(path)
	if err != nil {
		return nil, err
	}
	var resp APIResponse[map[string]json.RawMessage]
	if err := json.Unmarshal(body, &resp); err != nil {
		return nil, fmt.Errorf("failed to read the app settings: %w", err)
	}
	return resp.Data, nil
}

// UpdateAppSettings sends body to PUT path and returns the settings as stored. The API replaces
// every field of the app's update request, so body carries all of them.
func (c *Client) UpdateAppSettings(path string, body any) (map[string]json.RawMessage, error) {
	resp, err := c.Put(path, body)
	if err != nil {
		return nil, err
	}
	var parsed APIResponse[map[string]json.RawMessage]
	if err := json.Unmarshal(resp, &parsed); err != nil {
		return nil, fmt.Errorf("the app settings were updated, but the response could not be read: %w", err)
	}
	return parsed.Data, nil
}
