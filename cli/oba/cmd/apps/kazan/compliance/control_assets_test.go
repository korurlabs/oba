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

// controlAssetsAPI serves the control fixtures, the live update schema and the two asset keys the
// --asset tests name.
func controlAssetsAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	api := newAPI(t)
	api.ServeDocs("testdata/api-docs-compliance.json")
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(aksJSON))
	api.Respond("GET "+assetsURL+"?key=KAST-04", http.StatusOK, data(cloudJSON))
	return api
}

// --asset replaces assetIds in the one control update, with the version given and the other
// fields and links of the detail.
func TestControlUpdateAssetReplacesTheControlsAssets(t *testing.T) {
	api := controlAssetsAPI(t)
	api.Respond(controlRoute("PUT", idMFA, ""), http.StatusOK, `{"data":`+strings.Replace(mfaJSON, `"version":3`, `"version":4`, 1)+`}`)
	out, _, err := runCLI(t, `{"version": 3}`, "kazan", "compliance", "control", "update", "KCTL-01", "--asset", "kast-03",
		"--asset", "KAST-04")
	if err != nil || out != "Updated control "+mfaLabel+" (version 4)\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	want := `{"assetIds":["` + idAKS + `","` + idCloud + `"],"category":"IDENTITY","description":"Why",` +
		`"expected":"Every account signs in with MFA","name":"MFA enforced","outcome":"PASS","requirementIds":["` + idNIS2 + `"],` +
		`"version":3,"weight":10}`
	if body := api.Request(controlRoute("PUT", idMFA, "")).Body; body != want {
		t.Errorf("body = %s", body)
	}
	// With --json the updated control is the result.
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	if _, _, err := runCLI(t, `{"version": 3}`, "kazan", "compliance", "control", "update", "KCTL-01", "--asset", "KAST-03"); err != nil {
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
	api := controlAssetsAPI(t)
	protected := strings.Replace(mfaJSON, `"assetIds":[]`, `"assetIds":["`+idCloud+`","`+idAKS+`"]`, 1)
	api.Respond(controlRoute("GET", idMFA, ""), http.StatusOK, `{"data":`+protected+`}`)
	out, _, err := runCLI(t, `{"version": 3}`, "kazan", "compliance", "control", "update", "KCTL-01", "--asset", "KAST-03,KAST-04")
	if err != nil || out != "Nothing to update: control "+mfaLabel+" already has these values.\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	assertOnlyReads(t, api.Calls())
}

func TestControlUpdateFieldsAndAssetsTogether(t *testing.T) {
	api := controlAssetsAPI(t)
	api.Respond(controlRoute("PUT", idMFA, ""), http.StatusOK, `{"data":`+mfaJSON+`}`)
	out, _, err := runCLI(t, `{"version": 3, "weight": 20}`, "kazan", "compliance", "control", "update", "KCTL-01",
		"--asset", "KAST-03")
	if err != nil || out != "Updated control "+mfaLabel+" (version 3)\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	body := api.Request(controlRoute("PUT", idMFA, "")).Body
	if !strings.Contains(body, `"assetIds":["`+idAKS+`"]`) || !strings.Contains(body, `"weight":20`) {
		t.Errorf("body = %s", body)
	}
	if n := strings.Count(strings.Join(api.Calls(), "\n"), "PUT "); n != 1 {
		t.Errorf("%d writes, want 1: %v", n, api.Calls())
	}
}

// --asset still needs the version: the update replaces the control's links against it.
func TestControlUpdateAssetWithoutVersionWritesNothing(t *testing.T) {
	api := controlAssetsAPI(t)
	_, _, err := runCLI(t, "{}", "kazan", "compliance", "control", "update", "KCTL-01", "--asset", "KAST-03")
	if err == nil || !strings.Contains(err.Error(), `"version" is required`) {
		t.Errorf("err = %v", err)
	}
	assertOnlyReads(t, api.Calls())
}

// An asset key that matches nothing exactly is refused before any write.
func TestControlUpdateUnknownAssetWritesNothing(t *testing.T) {
	api := controlAssetsAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-30", http.StatusOK, data())
	_, _, err := runCLI(t, `{"version": 3}`, "kazan", "compliance", "control", "update", "KCTL-01", "--asset", "KAST-03,KAST-30")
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
