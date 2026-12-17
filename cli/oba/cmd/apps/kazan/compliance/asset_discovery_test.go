package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	idFound     = "a0000000-0000-4000-8000-000000000010"
	idFound2    = "a0000000-0000-4000-8000-000000000011"
	reviewURL   = assetsURL + "/review"
	syncURL     = "/kazan/compliance/discovery/sync"
	sourcesURL  = "/kazan/compliance/discovery/sources"
	sourcesJSON = `{"data":[{"source":"AZURE","lastRunAt":"2026-12-07T05:00:12Z","lastSucceededAt":"2026-12-07T05:00:00Z",` +
		`"lastError":null,"running":false,"newCount":3,"missingCount":1},{"source":"GITHUB","lastRunAt":null,` +
		`"lastSucceededAt":null,"lastError":"GIT_UPS_001","running":true,"newCount":0,"missingCount":0}]}`
)

// reviewAPI serves two discovered assets by id, foundJSON at version 0 and a second find at
// version 4, and the keyed asset KAST-03 a find can be linked to.
func reviewAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	api := newAPI(t)
	found2 := strings.Replace(strings.Replace(foundJSON, idFound, idFound2, 1), `"version":0`, `"version":4`, 1)
	api.Respond("GET "+assetsURL+"/"+idFound, http.StatusOK, `{"data":`+foundJSON+`}`)
	api.Respond("GET "+assetsURL+"/"+idFound2, http.StatusOK, `{"data":`+found2+`}`)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(aksJSON))
	return api
}

// A review sends every asset with the version just read and the decision's fields, in one call.
func TestAssetReviewInScopeSendsEachAssetWithItsVersion(t *testing.T) {
	api := reviewAPI(t)
	reviewed := strings.Replace(strings.Replace(foundJSON, `"key":null`, `"key":"KAST-10"`, 1), `"NEW"`, `"IN_SCOPE"`, 1)
	api.Respond("PUT "+reviewURL, http.StatusOK, data(reviewed))
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "review", idFound, idFound2, "--in-scope",
		"--owner", "CEO@example.com", "--c", "high", "--i", "high", "--a", "medium", "--yes")
	if err != nil {
		t.Fatal(err)
	}
	want := `{"assets":[{"assetId":"` + idFound + `","version":0},{"assetId":"` + idFound2 + `","version":4}],` +
		`"discoveryStatus":"IN_SCOPE","ownerId":"` + idCEO + `","confidentiality":"HIGH","integrity":"HIGH",` +
		`"availability":"MEDIUM","partOfAssetId":null,"reviewNote":null}`
	if body := api.Request("PUT " + reviewURL).Body; body != want {
		t.Errorf("body = %s", body)
	}
	if !strings.Contains(out, "KAST-10  prod-vault  IN_SCOPE") {
		t.Errorf("out =\n%s", out)
	}
}

func TestAssetReviewLinkResolvesTheParentExactly(t *testing.T) {
	api := reviewAPI(t)
	linked := strings.Replace(strings.Replace(foundJSON, `"NEW"`, `"LINKED"`, 1), `"version":0`, `"version":1,"partOf":{"id":"`+
		idAKS+`","key":"KAST-03","name":"AKS production cluster","criticality":"HIGH"}`, 1)
	api.Respond("PUT "+reviewURL, http.StatusOK, data(linked))
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "review", idFound, "--link", "kast-03", "--yes")
	if err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + reviewURL).Body
	if !strings.Contains(body, `"discoveryStatus":"LINKED"`) || !strings.Contains(body, `"partOfAssetId":"`+idAKS+`"`) {
		t.Errorf("body = %s", body)
	}
	if !strings.Contains(out, "prod-vault  LINKED  KAST-03  "+idFound) {
		t.Errorf("out =\n%s", out)
	}
}

func TestAssetReviewIgnoreSendsTheReason(t *testing.T) {
	api := reviewAPI(t)
	api.Respond("PUT "+reviewURL, http.StatusOK, data(foundJSON))
	if _, _, err := runCLI(t, "", "kazan", "compliance", "asset", "review", idFound, "--ignore", "dev sandbox", "--yes"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + reviewURL).Body
	if !strings.Contains(body, `"discoveryStatus":"IGNORED"`) || !strings.Contains(body, `"reviewNote":"dev sandbox"`) {
		t.Errorf("body = %s", body)
	}
}

// A review without exactly one decision, or with fields of another one, is refused before any call.
func TestAssetReviewRefusesAnUnclearDecision(t *testing.T) {
	api := reviewAPI(t)
	for args, want := range map[string]string{
		"":                           "give one of --in-scope, --link, --ignore or --new",
		"--in-scope --new":           "give only one of",
		"--ignore=":                  "--ignore needs the reason",
		"--new --owner CISO":         "--owner, --c, --i and --a go only with --in-scope",
		"--in-scope --c very-high":   "--c",
		"--link KAST-03 --ignore no": "give only one of",
	} {
		cmd := append([]string{"kazan", "compliance", "asset", "review", idFound, "--yes"}, strings.Fields(args)...)
		_, _, err := runCLI(t, "", cmd...)
		if err == nil || !strings.Contains(err.Error(), want) {
			t.Errorf("%q: err = %v, want %q", args, err, want)
		}
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

// An asset changed since the read refuses the whole review, and the message names it.
func TestAssetReviewOnAStaleVersionNamesTheAsset(t *testing.T) {
	api := reviewAPI(t)
	api.Respond("PUT "+reviewURL, http.StatusConflict, `{"success":false,"error":{"code":"KAZ_STA_032","message":"changed",`+
		`"errorValues":{"assetId":"`+idFound2+`","version":"5"}}}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "review", idFound, idFound2, "--new", "--yes")
	want := `asset "prod-vault" (` + idFound2 + `) changed since you read it (now version 5), run get again`
	if err == nil || !strings.Contains(err.Error(), want) {
		t.Errorf("err = %v, want %q", err, want)
	}
}

func TestAssetSyncPrintsOneLinePerSource(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+syncURL, http.StatusOK, sourcesJSON)
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "sync")
	if err != nil {
		t.Fatal(err)
	}
	lines := strings.Split(strings.TrimSpace(out), "\n")
	if len(lines) != 2 || !strings.HasPrefix(lines[0], "AZURE: last run ") || !strings.HasSuffix(lines[0], ", 3 new, 1 missing") ||
		lines[1] != "GITHUB: never ran, 0 new, 0 missing, running, failed: GIT_UPS_001" {
		t.Errorf("out =\n%s", out)
	}
}

// The cooldown is not waited out: the 429 comes back at once, with the wait of its Retry-After.
func TestAssetSyncInTheCooldownSaysHowLongToWait(t *testing.T) {
	api := newAPI(t)
	api.Handle("POST "+syncURL, func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Retry-After", "125")
		w.WriteHeader(http.StatusTooManyRequests)
	})
	_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "sync")
	if err == nil || err.Error() != "every discovery source synced less than 5 minutes ago; try again in 2m5s" {
		t.Errorf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestAssetSyncWhileEverySourceRuns(t *testing.T) {
	api := newAPI(t)
	api.Respond("POST "+syncURL, http.StatusConflict, `{"success":false,"error":{"code":"KAZ_STA_029","message":"running"}}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "sync")
	if err == nil || !strings.Contains(err.Error(), "every discovery source is syncing already") {
		t.Errorf("err = %v", err)
	}
}

// An asset changed since its read is refused with a message that says so.
func TestAssetUpdateOnAStaleVersionSaysTheAssetChanged(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(kast03JSON))
	api.Respond("PUT "+assetsURL+"/"+idKAST03, http.StatusConflict, `{"success":false,"error":{"code":"KAZ_STA_032",`+
		`"message":"changed","errorValues":{"assetId":"`+idKAST03+`","version":"6"}}}`)
	_, _, err := runCLI(t, `{"version": 5, "availability": "LOW"}`, "kazan", "compliance", "asset", "update", "KAST-03")
	if err == nil || err.Error() != "asset KAST-03 changed since you read it (now version 6), run get again" {
		t.Errorf("err = %v", err)
	}
}

// sources reads the sync state without starting a sync.
func TestAssetSourcesPrintsTheSyncStateWithoutSyncing(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+sourcesURL, http.StatusOK, sourcesJSON)
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "sources")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "GITHUB: never ran, 0 new, 0 missing, running, failed: GIT_UPS_001") {
		t.Errorf("out =\n%s", out)
	}
	if calls := api.Calls(); len(calls) != 1 || !strings.HasPrefix(calls[0], "GET ") {
		t.Errorf("calls = %v", calls)
	}
}
