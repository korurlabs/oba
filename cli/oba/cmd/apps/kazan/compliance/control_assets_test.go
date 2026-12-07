package compliance

import (
	"bytes"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

// protecting is an asset of the fixtures that lists control KCTL-01 among the controls it is
// protected by, as the asset list answers once the link exists.
func protecting(item string) string {
	return strings.Replace(item, `"risks":`, `"controls":[{"id":"`+idMFA+`","key":"KCTL-01","name":"MFA enforced","outcome":"PASS"}],"risks":`, 1)
}

const mfaLabel = `KCTL-01 "MFA enforced" (` + idMFA + `)`

func controlAssetsAPI(t *testing.T, list ...string) *clitest.MockAPI {
	t.Helper()
	api := newAPI(t)
	api.Respond("GET "+controlsURL+"?key=KCTL-01", http.StatusOK, `{"data":[`+mfaJSON+`]}`)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(aksJSON))
	api.Respond("GET "+assetsURL+"?key=KAST-04", http.StatusOK, data(cloudJSON))
	api.Respond("GET "+assetsURL, http.StatusOK, data(list...))
	return api
}

func TestControlUpdateAssetReplacesTheControlsAssets(t *testing.T) {
	api := controlAssetsAPI(t, protecting(aksJSON), withKey(protecting(cloudJSON), idCloud, "a9", "KAST-04", "KAST-09"))
	api.Respond(controlRoute("PUT", idMFA, "/assets"), http.StatusOK, `{"data":[]}`)
	out, _, err := runCLI(t, "{}", "kazan", "compliance", "control", "update", "KCTL-01", "--asset", "kast-03",
		"--asset", "KAST-04")
	if err != nil || out != "Set the assets of control "+mfaLabel+": KAST-03, KAST-04\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request(controlRoute("PUT", idMFA, "/assets")).Body; body != `{"assetIds":["`+idAKS+`","`+idCloud+`"]}` {
		t.Errorf("body = %s", body)
	}
	// With --json the control stays the result, as without --asset.
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	if _, _, err := runCLI(t, "{}", "kazan", "compliance", "control", "update", "KCTL-01", "--asset", "KAST-03"); err != nil {
		t.Fatal(err)
	}
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	if got := buf.String(); !strings.Contains(got, `"key": "KCTL-01"`) || strings.HasPrefix(strings.TrimSpace(got), "[") {
		t.Errorf("json = %s", got)
	}
}

func TestControlUpdateAssetWritesNothingWhenTheSetIsTheSame(t *testing.T) {
	api := controlAssetsAPI(t, protecting(cloudJSON), protecting(aksJSON))
	out, _, err := runCLI(t, "{}", "kazan", "compliance", "control", "update", "KCTL-01", "--asset", "KAST-03,KAST-04")
	if err != nil || out != "Nothing to change: control "+mfaLabel+" already protects KAST-03, KAST-04.\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	assertOnlyReads(t, api.Calls())
}

func TestControlUpdateFieldsAndAssetsTogether(t *testing.T) {
	api := controlAssetsAPI(t)
	api.ServeDocs("testdata/api-docs-control-update.json")
	api.Respond(controlRoute("PUT", idMFA, ""), http.StatusOK, updatedMFA())
	api.Respond(controlRoute("PUT", idMFA, "/assets"), http.StatusOK, `{"data":[]}`)
	out, _, err := runCLI(t, `{"version": 3, "weight": 20}`, "kazan", "compliance", "control", "update", "KCTL-01",
		"--asset", "KAST-03")
	if err != nil || out != "Updated control "+mfaLabel+" (version 4)\nSet the assets of control "+mfaLabel+": KAST-03\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request(controlRoute("PUT", idMFA, "/assets")).Body; body != `{"assetIds":["`+idAKS+`"]}` {
		t.Errorf("body = %s", body)
	}
}

// An asset key that matches nothing exactly is refused before any write.
func TestControlUpdateUnknownAssetWritesNothing(t *testing.T) {
	api := controlAssetsAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-30", http.StatusOK, data())
	_, _, err := runCLI(t, "{}", "kazan", "compliance", "control", "update", "KCTL-01", "--asset", "KAST-03,KAST-30")
	if err == nil || !strings.Contains(err.Error(), "asset KAST-30 not found") {
		t.Errorf("err = %v", err)
	}
	assertOnlyReads(t, api.Calls())
}

func TestAssetGetPrintsItsControls(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(protecting(aksJSON)))
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "get", "KAST-03")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "\nControls:") || !strings.Contains(out, "\n  KCTL-01  PASS  MFA enforced\n") {
		t.Errorf("out =\n%s", out)
	}
}
