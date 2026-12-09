package client

// azureConnectionsPath is the Azure connection list of the organization of the X-Organization-ID
// header. Only organization admins may read it.
const azureConnectionsPath = "/azure/connections"

// AzureConnection is the part of an Azure connection (AzureConnectionResponse) a command needs to
// name it and to tell whether it can be used: a backup vault is only read through a CONNECTED one.
// The setup values and the subscriptions the API also sends are not read.
type AzureConnection struct {
	ID        string  `json:"id"`
	Name      string  `json:"name"`
	TenantID  string  `json:"tenantId"`
	Status    string  `json:"status"`
	LastError *string `json:"lastError"`
}

// ListAzureConnections reads every Azure connection of the organization in name order. The API
// sends the whole list in one answer, without pages, and only to organization admins.
func (c *Client) ListAzureConnections() ([]AzureConnection, error) {
	body, err := c.Get(azureConnectionsPath)
	if err != nil {
		return nil, err
	}
	return parseData[[]AzureConnection](body, "the Azure connections")
}
