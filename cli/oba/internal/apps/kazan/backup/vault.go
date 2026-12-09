package backup

import (
	"errors"
	"fmt"
	"net/http"
	"regexp"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// maxVaultIDLength is the longest resource id the follow endpoint accepts.
const maxVaultIDLength = 1024

// vaultIDShape is the form of a backup vault's resource id the API accepts:
// /subscriptions/<uuid>/resourceGroups/<group>/providers/Microsoft.DataProtection/backupVaults/<name>.
// The fixed words match with case ignored, as Azure treats resource ids.
const vaultIDShape = "/subscriptions/<subscription id>/resourceGroups/<group>/providers/" +
	"Microsoft.DataProtection/backupVaults/<vault name>"

// Each part of the vault id must be safe in a Resource Manager path, as the API checks it: the
// characters below, and never "." or "..".
var (
	vaultIDSegment      = regexp.MustCompile(`^[A-Za-z0-9._()-]+$`)
	vaultIDSubscription = regexp.MustCompile(`^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$`)
)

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

// Check refuses a missing connection and a vault id that is missing, too long or not the resource
// id of a backup vault, without a call.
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
	return checkVaultResourceID(vaultID)
}

// checkVaultResourceID refuses an id the API would refuse for its shape (AZR_VAL_002) or its type
// (AZR_VAL_004), so that a typo costs no connection lookup and the message shows the expected form.
func checkVaultResourceID(id string) error {
	parts := strings.Split(id, "/")
	if len(parts) != 9 || parts[0] != "" ||
		!strings.EqualFold(parts[1], "subscriptions") ||
		!strings.EqualFold(parts[3], "resourceGroups") ||
		!strings.EqualFold(parts[5], "providers") ||
		!vaultIDSubscription.MatchString(parts[2]) {
		return fmt.Errorf("--vault-id %q is not an Azure resource id; expected %s", guardrail.OneLine(id), vaultIDShape)
	}
	for _, part := range []string{parts[4], parts[6], parts[7], parts[8]} {
		if part == "." || part == ".." || !vaultIDSegment.MatchString(part) {
			return fmt.Errorf("--vault-id %q is not an Azure resource id: %q is not allowed in it; expected %s",
				guardrail.OneLine(id), guardrail.OneLine(part), vaultIDShape)
		}
	}
	if !strings.EqualFold(parts[6], "Microsoft.DataProtection") || !strings.EqualFold(parts[7], "backupVaults") {
		return fmt.Errorf("--vault-id names a %s/%s resource, not a backup vault; expected %s",
			guardrail.OneLine(parts[6]), guardrail.OneLine(parts[7]), vaultIDShape)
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
