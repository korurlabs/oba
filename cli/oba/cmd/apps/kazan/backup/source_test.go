package backup

import (
	"bytes"
	"net/http"
	"strings"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	sourcesURL = "/kazan/backup-sources"
	idPostgres = "a0000000-0000-4000-8000-000000000001"
	idBlob     = "a0000000-0000-4000-8000-000000000002"
	idOrphan   = "a0000000-0000-4000-8000-000000000003"
	idFind     = "b0000000-0000-4000-8000-000000000001"
	idKeyed    = "b0000000-0000-4000-8000-000000000002"
	findURL    = "/kazan/compliance/assets/" + idFind
	keyedURL   = "/kazan/compliance/assets/" + idKeyed

	postgresRow = `{"id":"` + idPostgres + `","name":"prod-postgres","system":"AZURE_POSTGRESQL_FLEXIBLE",` +
		`"resourceName":"prod-postgres","status":"HEALTHY","statusReason":"RECENT_BACKUP","lastError":null,` +
		`"lastBackupAt":"2026-12-08T20:42:38Z","lastSyncedAt":"2026-12-08T23:15:01Z","retentionDays":7,` +
		`"schedulePeriod":null,"containerCount":null,"vaultName":null,"assetId":"` + idFind + `",` +
		`"asset":{"id":"` + idFind + `","key":null,"name":"prod-postgres","criticality":null},"assetMissing":false}`
	blobRow = `{"id":"` + idBlob + `","name":"prodfilessa","system":"AZURE_STORAGE_BLOB","resourceName":"prodfilessa",` +
		`"status":"NEEDS_ATTENTION","statusReason":"LAST_BACKUP_TOO_OLD","lastError":null,"lastBackupAt":null,` +
		`"lastSyncedAt":null,"retentionDays":30,"schedulePeriod":"P1D","containerCount":2,"vaultName":"prod-backups",` +
		`"assetId":"` + idKeyed + `","asset":{"id":"` + idKeyed + `","key":"KAST-03","name":"Files storage",` +
		`"criticality":"HIGH"},"assetMissing":false}`
	orphanRow = `{"id":"` + idOrphan + `","name":"legacy-db","system":"AZURE_POSTGRESQL_FLEXIBLE",` +
		`"resourceName":"legacy-db","status":"PENDING","statusReason":"NOT_CHECKED","assetId":null,"asset":null,` +
		`"assetMissing":true}`
	findAsset = `{"data":{"id":"` + idFind + `","key":null,"name":"prod-postgres","status":"ACTIVE","source":"AZURE",` +
		`"discoveryStatus":"LINKED","resourceType":"AZURE_POSTGRESQL_SERVER","version":1}}`
	keyedAsset = `{"data":{"id":"` + idKeyed + `","key":"KAST-03","name":"Files storage","status":"ACTIVE",` +
		`"source":"AZURE","discoveryStatus":"IN_SCOPE","resourceType":"AZURE_STORAGE_ACCOUNT","version":4}}`
)

func newRoot() *cobra.Command {
	return clitest.AppRoot("kazan", NewCmd())
}

func runCLI(t *testing.T, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, newRoot(), "", args...)
}

// newBackupAPI starts a mock API signed in to OrgIDAcme. SetupHome clears OBA_TOKEN and the API
// URL variables, so no call leaves the test.
func newBackupAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	api := clitest.NewMockAPI(t)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	return api
}

func TestSourceListShowsEachSourceWithItsAssetAndMarksNoAsset(t *testing.T) {
	api := newBackupAPI(t)
	api.Respond("GET "+sourcesURL, http.StatusOK, `{"data":[`+postgresRow+`,`+blobRow+`,`+orphanRow+`]}`)
	api.Respond("GET "+findURL, http.StatusOK, findAsset)
	api.Respond("GET "+keyedURL, http.StatusOK, keyedAsset)
	out, _, err := runCLI(t, "kazan", "backup", "source", "list")
	if err != nil {
		t.Fatal(err)
	}
	lines := strings.Split(strings.TrimRight(out, "\n"), "\n")
	if len(lines) != 4 {
		t.Fatalf("out = %q", out)
	}
	for _, want := range []string{"NAME", "SYSTEM", "STATUS", "ASSET", "ASSET TYPE", "ASSET STATUS", "DISCOVERY", "ID"} {
		if !strings.Contains(lines[0], want) {
			t.Errorf("header %q lacks %q", lines[0], want)
		}
	}
	wantRows := [][]string{
		{"prod-postgres", "AZURE_POSTGRESQL_FLEXIBLE", "HEALTHY", "(find) prod-postgres", "AZURE_POSTGRESQL_SERVER", "ACTIVE", "LINKED", idPostgres},
		{"prodfilessa", "AZURE_STORAGE_BLOB", "NEEDS_ATTENTION", "KAST-03", "AZURE_STORAGE_ACCOUNT", "ACTIVE", "IN_SCOPE", idBlob},
		{"legacy-db", "AZURE_POSTGRESQL_FLEXIBLE", "PENDING", "NO ASSET", "-", "-", "-", idOrphan},
	}
	for i, want := range wantRows {
		line := lines[i+1]
		for _, field := range want {
			if !strings.Contains(line, field) {
				t.Errorf("row %d %q lacks %q", i+1, line, field)
			}
		}
	}
	want := []string{"GET " + sourcesURL, "GET " + findURL, "GET " + keyedURL}
	if calls := api.Calls(); strings.Join(calls, ",") != strings.Join(want, ",") {
		t.Errorf("calls = %v, want %v", calls, want)
	}
}

func TestSourceListReadsAnAssetSharedBySourcesOnce(t *testing.T) {
	api := newBackupAPI(t)
	second := strings.Replace(postgresRow, idPostgres, idOrphan, 1)
	api.Respond("GET "+sourcesURL, http.StatusOK, `{"data":[`+postgresRow+`,`+second+`]}`)
	api.Respond("GET "+findURL, http.StatusOK, findAsset)
	if _, _, err := runCLI(t, "kazan", "backup", "source", "list"); err != nil {
		t.Fatal(err)
	}
	if calls := api.Calls(); len(calls) != 2 {
		t.Errorf("calls = %v", calls)
	}
}

func TestSourceListMarksAnAssetTheAPIDoesNotFind(t *testing.T) {
	api := newBackupAPI(t)
	api.Respond("GET "+sourcesURL, http.StatusOK, `{"data":[`+postgresRow+`]}`)
	api.Respond("GET "+findURL, http.StatusNotFound, `{"error":{"code":"KAZ_NOT_027","message":"Asset not found."}}`)
	out, _, err := runCLI(t, "kazan", "backup", "source", "list")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "(find) prod-postgres") || !strings.Contains(out, "NOT FOUND") {
		t.Errorf("out = %q", out)
	}
}

func TestSourceListStopsWhenAnAssetReadFails(t *testing.T) {
	api := newBackupAPI(t)
	api.Respond("GET "+sourcesURL, http.StatusOK, `{"data":[`+postgresRow+`]}`)
	api.Respond("GET "+findURL, http.StatusForbidden, `{"error":{"code":"APP_SEC_001","message":"No access."}}`)
	_, _, err := runCLI(t, "kazan", "backup", "source", "list")
	if err == nil || client.ExitCode(err) != 3 || !strings.Contains(err.Error(), "failed to read asset "+idFind) {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
}

func TestSourceListSendsTheFilters(t *testing.T) {
	api := newBackupAPI(t)
	api.Handle("GET "+sourcesURL, func(w http.ResponseWriter, r *http.Request) {
		q := r.URL.Query()
		if q.Get("status") != "NEEDS_ATTENTION" || q.Get("system") != "AZURE_STORAGE_BLOB" ||
			q.Get("search") != "prod" || q.Get("assetMissing") != "true" {
			t.Errorf("query = %q", r.URL.RawQuery)
		}
		clitest.WriteJSON(w, `{"data":[]}`)
	})
	out, _, err := runCLI(t, "kazan", "backup", "source", "list", "--status", "needs-attention",
		"--system", "azure_storage_blob", "--search", " prod ", "--no-asset")
	if err != nil {
		t.Fatal(err)
	}
	if out != "No backup sources found.\n" {
		t.Errorf("out = %q", out)
	}
}

func TestSourceListRefusesAnUnknownStatusBeforeAnyCall(t *testing.T) {
	api := newBackupAPI(t)
	_, _, err := runCLI(t, "kazan", "backup", "source", "list", "--status", "broken")
	if err == nil || !strings.Contains(err.Error(), `invalid status "broken"`) {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestSourceListJSONPrintsTheSourcesNotTheAssets(t *testing.T) {
	api := newBackupAPI(t)
	api.Respond("GET "+sourcesURL, http.StatusOK, `{"data":[`+postgresRow+`]}`)
	api.Respond("GET "+findURL, http.StatusOK, findAsset)
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	if _, _, err := runCLI(t, "kazan", "backup", "source", "list"); err != nil {
		t.Fatal(err)
	}
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	got := strings.TrimSpace(buf.String())
	if !strings.HasPrefix(got, "[") || !strings.Contains(got, `"id": "`+idPostgres+`"`) ||
		strings.Contains(got, "discoveryStatus") {
		t.Errorf("json = %s", got)
	}
}

func TestSourceGetPrintsEveryFieldWithTheAsset(t *testing.T) {
	api := newBackupAPI(t)
	detail := strings.TrimSuffix(blobRow, "}") + `,"connectionId":"c0000000-0000-4000-8000-000000000001",` +
		`"connectionName":"Production","resourceId":"/subscriptions/s/resourceGroups/prod/providers/` +
		`Microsoft.Storage/storageAccounts/prodfilessa","subscriptionId":"d0000000-0000-4000-8000-000000000001",` +
		`"subscriptionName":"Prod","resourceGroup":"prod","geoRedundant":true,"vaultResourceGroup":"backup",` +
		`"vaultCopyEnabled":true,"blobSoftDeleteDays":14,"scheduleTime":"04:00","containers":[` +
		`{"id":"x1","name":"invoices","inVaultCopy":true},{"id":"x2","name":"tmp","inVaultCopy":false}],` +
		`"createdAt":"2026-12-01T10:00:00Z","updatedAt":"2026-12-05T10:00:00Z","vaultLastError":null}`
	api.Respond("GET "+sourcesURL+"/"+idBlob, http.StatusOK, `{"data":`+detail+`}`)
	api.Respond("GET "+keyedURL, http.StatusOK, keyedAsset)
	out, _, err := runCLI(t, "kazan", "backup", "source", "get", idBlob)
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{
		"Name:                       prodfilessa\n",
		"Status reason:              LAST_BACKUP_TOO_OLD\n",
		"Asset:                      KAST-03\n",
		"Asset name:                 Files storage\n",
		"Asset type:                 AZURE_STORAGE_ACCOUNT\n",
		"Asset status:               ACTIVE\n",
		"Asset discovery status:     IN_SCOPE\n",
		"Asset criticality:          HIGH\n",
		"Connection:                 Production\n",
		"Geo-redundant:              yes\n",
		"Schedule time (UTC):        04:00\n",
		"Blob soft delete days:      14\n",
		"  invoices  in vault copy\n",
		"  tmp\n",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("out lacks %q:\n%s", want, out)
		}
	}
}

func TestSourceGetWithoutAssetSaysNoAsset(t *testing.T) {
	api := newBackupAPI(t)
	api.Respond("GET "+sourcesURL+"/"+idOrphan, http.StatusOK, `{"data":`+orphanRow+`}`)
	out, _, err := runCLI(t, "kazan", "backup", "source", "get", idOrphan)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Asset:                      NO ASSET\n") || strings.Contains(out, "Asset type:") ||
		!strings.Contains(out, "Asset missing:              yes\n") {
		t.Errorf("out = %q", out)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestSourceGetUnknownIDExits2(t *testing.T) {
	api := newBackupAPI(t)
	api.Respond("GET "+sourcesURL+"/"+idOrphan, http.StatusNotFound,
		`{"error":{"code":"KAZ_NOT_023","message":"Backup source not found."}}`)
	_, _, err := runCLI(t, "kazan", "backup", "source", "get", idOrphan)
	if err == nil || client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "KAZ_NOT_023") {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
}

func TestSourceGetRefusesANameBeforeAnyCall(t *testing.T) {
	api := newBackupAPI(t)
	_, _, err := runCLI(t, "kazan", "backup", "source", "get", "prod-postgres")
	if err == nil || !strings.Contains(err.Error(), `invalid backup source id "prod-postgres"`) {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestSourceGetJSONPrintsTheDetail(t *testing.T) {
	api := newBackupAPI(t)
	api.Respond("GET "+sourcesURL+"/"+idPostgres, http.StatusOK, `{"data":`+postgresRow+`}`)
	api.Respond("GET "+findURL, http.StatusOK, findAsset)
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	if _, _, err := runCLI(t, "kazan", "backup", "source", "get", idPostgres); err != nil {
		t.Fatal(err)
	}
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	got := strings.TrimSpace(buf.String())
	if !strings.HasPrefix(got, "{") || !strings.Contains(got, `"name": "prod-postgres"`) ||
		strings.Contains(got, "discoveryStatus") {
		t.Errorf("json = %s", got)
	}
}
