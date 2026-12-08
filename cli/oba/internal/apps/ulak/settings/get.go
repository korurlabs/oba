// Package settings reads and changes the key prefixes of the current organization: the prefix
// the API puts before the number of each new key, one per kind of key.
package settings

import "github.com/korurlabs/oba-cli/internal/dojo/client"

// Get reads the prefix of every kind of key of the client's organization, in the API's order.
func Get(c *client.Client) ([]client.KeyPrefix, error) {
	return c.ListKeyPrefixes()
}
