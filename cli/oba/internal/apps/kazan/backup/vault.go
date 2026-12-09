package backup

import (
	"errors"
	"fmt"
	"net/http"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// maxVaultIDLength is the longest resource id the follow endpoint accepts.
const maxVaultIDLength = 1024

// errNoConnection and errNoVaultID refuse a follow that names no connection or no vault, before
// any call. A picker is not offered: the command must run the same way in a script and on a
// terminal.
var (
	errNoConnection = errors.New("--connection is required: pass the name or the id of an Azure connection")
	errNoVaultID    = errors.New("--vault-id is required: pass the Azure resource id of the backup vault")
)

// FollowInput names the vault to follow and the Azure connection to read it through.
type FollowInput struct {
	Connection string
	VaultID    string
}

// Check refuses a missing connection, a missing vault id or one that is too long, without a call.
// The shape of the resource id is left to the API, which names what is wrong with it.
func (in FollowInput) Check() error {
	if strings.TrimSpace(in.Connection) == "" {
		return errNoConnection
	}
	vaultID := strings.TrimSpace(in.VaultID)
	if vaultID == "" {
		return errNoVaultID
	}
	if len(vaultID) > maxVaultIDLength {
		return fmt.Errorf("--vault-id is longer than %d characters", maxVaultIDLength)
	}
	return nil
}

// FollowResult is the followed vault with the connection it was read through.
type FollowResult struct {
	Vault      client.BackupVault
	Connection client.AzureConnection
}

// FollowVault resolves the connection of in to exactly one Azure connection, then follows the
// vault through it. The connection lookup stays out of --json, so that the vault is the result.
func FollowVault(c *client.Client, in FollowInput) (FollowResult, error) {
	if err := in.Check(); err != nil {
		return FollowResult{}, err
	}
	conn, err := ResolveConnection(c, in.Connection)
	if err != nil {
		return FollowResult{}, err
	}
	vault, err := c.FollowBackupVault(client.BackupVaultFollowRequest{
		ConnectionID: conn.ID,
		ResourceID:   strings.TrimSpace(in.VaultID),
	})
	if err != nil {
		return FollowResult{}, err
	}
	return FollowResult{Vault: vault, Connection: conn}, nil
}

// ResolveConnection finds the Azure connection arg names among all the connections of the
// organization: by id, else by exact name, else by name with case ignored. A follow is a write,
// so nothing is matched partially and several matches are refused with their ids.
func ResolveConnection(c *client.Client, arg string) (client.AzureConnection, error) {
	arg = strings.TrimSpace(arg)
	if arg == "" {
		return client.AzureConnection{}, errNoConnection
	}
	connections, err := c.Unrecorded().ListAzureConnections()
	if err != nil {
		return client.AzureConnection{}, err
	}
	return matchConnection(connections, arg)
}

// matchConnection picks the connection arg names. An id that is not listed belongs to no
// connection of this organization and exits 2, as the API's 404 would.
func matchConnection(connections []client.AzureConnection, arg string) (client.AzureConnection, error) {
	if userinput.IsID(arg) {
		for _, conn := range connections {
			if strings.EqualFold(conn.ID, arg) {
				return conn, nil
			}
		}
		return client.AzureConnection{}, connectionNotFound(arg)
	}
	for _, conn := range connections {
		if conn.Name == arg {
			return conn, nil
		}
	}
	var matches []client.AzureConnection
	for _, conn := range connections {
		if strings.EqualFold(conn.Name, arg) {
			matches = append(matches, conn)
		}
	}
	switch len(matches) {
	case 1:
		return matches[0], nil
	case 0:
		return client.AzureConnection{}, connectionNotFound(arg)
	default:
		lines := make([]string, len(matches))
		for i, conn := range matches {
			lines[i] = fmt.Sprintf("  %s  %s", conn.ID, guardrail.OneLine(conn.Name))
		}
		return client.AzureConnection{}, fmt.Errorf("%d Azure connections are named %q; pass the connection id instead:\n%s",
			len(matches), arg, strings.Join(lines, "\n"))
	}
}

func connectionNotFound(arg string) error {
	return &client.APIError{
		Status:  http.StatusNotFound,
		Message: fmt.Sprintf("Azure connection %q not found in this organization", arg),
	}
}
