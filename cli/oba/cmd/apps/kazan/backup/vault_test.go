package backup

import (
	"bytes"
	"encoding/json"
	"io"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	vaultsURL      = "/kazan/backup-vaults"
	connectionsURL = "/azure/connections"
	idConnProd     = "c0000000-0000-4000-8000-000000000001"
	idConnTest     = "c0000000-0000-4000-8000-000000000002"
	idConnTwin     = "c0000000-0000-4000-8000-000000000003"
	idVault        = "d0000000-0000-4000-8000-000000000001"
	idAdded        = "e0000000-0000-4000-8000-000000000001"
	vaultResource  = "/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/resourceGroups/prod/providers/" +
		"Microsoft.DataProtection/backupVaults/prod-backups"
	leftOut = "/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/resourceGroups/prod/providers/" +
		"Microsoft.Storage/storageAccounts/prodarchivesa"

	connections = `{"data":[` +
		`{"id":"` + idConnProd + `","name":"Production","tenantId":"t","status":"CONNECTED","subscriptions":[]},` +
		`{"id":"` + idConnTest + `","name":"test","tenantId":"t","status":"CONNECTED","subscriptions":[]},` +
		`{"id":"` + idConnTwin + `","name":"TEST","tenantId":"t","status":"PENDING","subscriptions":[]}]}`
	followedVault = `{"data":{"id":"` + idVault + `","name":"prod-backups","resourceId":"` + vaultResource + `",` +
		`"sources":[{"id":"` + idAdded + `","name":"prodfilessa"}],"resourcesNotInInventory":["` + leftOut + `"]}}`
)

// newFollowAPI serves the connection list and a follow that checks the body it receives.
func newFollowAPI(t *testing.T, wantConnection string) {
	t.Helper()
	api := newBackupAPI(t)
	api.Respond("GET "+connectionsURL, http.StatusOK, connections)
	api.Handle("POST "+vaultsURL, func(w http.ResponseWriter, r *http.Request) {
		raw, err := io.ReadAll(r.Body)
		if err != nil {
			t.Fatal(err)
		}
		var req map[string]string
		if err := json.Unmarshal(raw, &req); err != nil {
			t.Fatal(err)
		}
		if req["connectionId"] != wantConnection || req["resourceId"] != vaultResource || len(req) != 2 {
			t.Errorf("body = %s", raw)
		}
		w.WriteHeader(http.StatusCreated)
		_, _ = io.WriteString(w, followedVault)
	})
	t.Cleanup(func() {
		want := []string{"GET " + connectionsURL, "POST " + vaultsURL}
		if calls := api.Calls(); strings.Join(calls, ",") != strings.Join(want, ",") {
			t.Errorf("calls = %v, want %v", calls, want)
		}
	})
}

func TestVaultFollowByNamePrintsTheVaultTheSourcesAndTheAccountsLeftOut(t *testing.T) {
	newFollowAPI(t, idConnProd)
	out, _, err := runCLI(t, "kazan", "backup", "vault", "follow", "--connection", "Production", "--vault-id", " "+vaultResource+" ")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{
		"Vault:       prod-backups\n",
		"ID:          " + idVault + "\n",
		"Azure ID:    " + vaultResource + "\n",
		"Connection:  Production (" + idConnProd + ")\n",
		"Sources added (1):\n  " + idAdded + "  prodfilessa\n",
		"Not in the asset inventory, no source added (1):\n  " + leftOut + "\n",
		"oba kazan compliance asset sync",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("out lacks %q:\n%s", want, out)
		}
	}
}

func TestVaultFollowByIDUsesThatConnection(t *testing.T) {
	newFollowAPI(t, idConnTest)
	if _, _, err := runCLI(t, "kazan", "backup", "vault", "follow", "--connection", strings.ToUpper(idConnTest), "--vault-id", vaultResource); err != nil {
		t.Fatal(err)
	}
}

func TestVaultFollowPrefersTheExactNameOverACaseIgnoredOne(t *testing.T) {
	newFollowAPI(t, idConnTwin)
	if _, _, err := runCLI(t, "kazan", "backup", "vault", "follow", "--connection", "TEST", "--vault-id", vaultResource); err != nil {
		t.Fatal(err)
	}
}

func TestVaultFollowWithNothingNewSaysNoneAndNoInventoryHint(t *testing.T) {
	api := newBackupAPI(t)
	api.Respond("GET "+connectionsURL, http.StatusOK, connections)
	api.Respond("POST "+vaultsURL, http.StatusOK, `{"data":{"id":"`+idVault+`","name":"prod-backups","resourceId":"`+
		vaultResource+`","sources":[],"resourcesNotInInventory":[]}}`)
	out, _, err := runCLI(t, "kazan", "backup", "vault", "follow", "--connection", "Production", "--vault-id", vaultResource)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Sources added: none\n") || strings.Contains(out, "inventory") {
		t.Errorf("out = %q", out)
	}
}

func TestVaultFollowRefusesANameSeveralConnectionsShareWithoutAFollow(t *testing.T) {
	api := newBackupAPI(t)
	api.Respond("GET "+connectionsURL, http.StatusOK, connections)
	_, _, err := runCLI(t, "kazan", "backup", "vault", "follow", "--connection", "Test", "--vault-id", vaultResource)
	if err == nil || !strings.Contains(err.Error(), `2 Azure connections are named "Test"`) ||
		!strings.Contains(err.Error(), idConnTest) || !strings.Contains(err.Error(), idConnTwin) {
		t.Fatalf("err = %v", err)
	}
	// No POST route is registered: a follow would already have failed the test.
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestVaultFollowUnknownOrPartialConnectionExits2WithoutAFollow(t *testing.T) {
	for _, arg := range []string{"Prod", "c0000000-0000-4000-8000-0000000000ff"} {
		t.Run(arg, func(t *testing.T) {
			api := newBackupAPI(t)
			api.Respond("GET "+connectionsURL, http.StatusOK, connections)
			_, _, err := runCLI(t, "kazan", "backup", "vault", "follow", "--connection", arg, "--vault-id", vaultResource)
			if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "not found in this organization") {
				t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
			}
			if calls := api.Calls(); len(calls) != 1 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestVaultFollowRefusesMissingFlagsBeforeAnyCall(t *testing.T) {
	cases := map[string][]string{
		"--connection is required": {"--vault-id", vaultResource},
		"--vault-id is required":   {"--connection", "Production", "--vault-id", "  "},
		"--vault-id is longer":     {"--connection", "Production", "--vault-id", strings.Repeat("a", 1025)},
	}
	for want, flags := range cases {
		t.Run(want, func(t *testing.T) {
			api := newBackupAPI(t)
			args := append([]string{"kazan", "backup", "vault", "follow"}, flags...)
			_, _, err := runCLI(t, args...)
			if err == nil || !strings.Contains(err.Error(), want) {
				t.Fatalf("err = %v", err)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestVaultFollowRefusesAnIDThatIsNotABackupVaultBeforeAnyCall(t *testing.T) {
	const sub = "/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d"
	cases := map[string]struct{ id, want string }{
		"not a path":        {"prod-backups", "is not an Azure resource id"},
		"no leading slash":  {strings.TrimPrefix(vaultResource, "/"), "is not an Azure resource id"},
		"bad subscription":  {"/subscriptions/prod/resourceGroups/prod/providers/Microsoft.DataProtection/backupVaults/v", "is not an Azure resource id"},
		"child resource":    {vaultResource + "/backupInstances/i", "is not an Azure resource id"},
		"empty group":       {sub + "/resourceGroups//providers/Microsoft.DataProtection/backupVaults/v", "is not allowed"},
		"parent segment":    {sub + "/resourceGroups/../providers/Microsoft.DataProtection/backupVaults/v", "is not allowed"},
		"bad character":     {sub + "/resourceGroups/prod/providers/Microsoft.DataProtection/backupVaults/v?x=1", "is not allowed"},
		"storage account":   {leftOut, "names a Microsoft.Storage/storageAccounts resource, not a backup vault"},
		"recovery services": {sub + "/resourceGroups/prod/providers/Microsoft.RecoveryServices/vaults/v", "not a backup vault"},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			api := newBackupAPI(t)
			_, _, err := runCLI(t, "kazan", "backup", "vault", "follow", "--connection", "Production", "--vault-id", tc.id)
			if err == nil || !strings.Contains(err.Error(), tc.want) || !strings.Contains(err.Error(), "backupVaults/<vault name>") {
				t.Fatalf("err = %v", err)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestVaultFollowAcceptsTheFixedWordsInAnyCase(t *testing.T) {
	api := newBackupAPI(t)
	api.Respond("GET "+connectionsURL, http.StatusOK, connections)
	api.Respond("POST "+vaultsURL, http.StatusCreated, followedVault)
	lower := "/SUBSCRIPTIONS/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/resourcegroups/prod/PROVIDERS/" +
		"microsoft.dataprotection/BACKUPVAULTS/prod-backups"
	if _, _, err := runCLI(t, "kazan", "backup", "vault", "follow", "--connection", "Production", "--vault-id", lower); err != nil {
		t.Fatal(err)
	}
}

func TestVaultFollowPassesTheAPIRefusalOn(t *testing.T) {
	cases := []struct {
		status int
		code   string
		exit   int
	}{
		{http.StatusNotFound, "AZR_NOT_001", 2},
		{http.StatusConflict, "AZR_STA_001", 1},
		{http.StatusConflict, "AZR_STA_006", 1},
		{http.StatusNotFound, "AZR_NOT_004", 2},
		{http.StatusUnprocessableEntity, "AZR_VAL_002", 1},
		{http.StatusForbidden, "ORG_SEC_003", 3},
	}
	for _, tc := range cases {
		t.Run(tc.code, func(t *testing.T) {
			api := newBackupAPI(t)
			api.Respond("GET "+connectionsURL, http.StatusOK, connections)
			api.Respond("POST "+vaultsURL, tc.status, `{"error":{"code":"`+tc.code+`","message":"refused"}}`)
			_, _, err := runCLI(t, "kazan", "backup", "vault", "follow", "--connection", "Production", "--vault-id", vaultResource)
			if client.ExitCode(err) != tc.exit || !strings.Contains(err.Error(), tc.code) {
				t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
			}
		})
	}
}

func TestVaultFollowJSONPrintsTheVaultNotTheConnections(t *testing.T) {
	newFollowAPI(t, idConnProd)
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	if _, _, err := runCLI(t, "kazan", "backup", "vault", "follow", "--connection", "Production", "--vault-id", vaultResource); err != nil {
		t.Fatal(err)
	}
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	got := strings.TrimSpace(buf.String())
	if !strings.HasPrefix(got, "{") || !strings.Contains(got, `"resourcesNotInInventory"`) ||
		strings.Contains(got, "tenantId") {
		t.Errorf("json = %s", got)
	}
}
