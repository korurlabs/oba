package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// assetCreateJSON is an asset create object without its owner.
const assetCreateJSON = `{"name": "AKS production cluster", "category": "INFRASTRUCTURE",
  "confidentiality": "HIGH", "integrity": "HIGH", "availability": "HIGH"}`

// An asset without --owner or ownerId is refused before any call.
func TestAssetCreateWithoutAnOwnerIsRefused(t *testing.T) {
	assertWriteRefused(t, assetCreateJSON, "an asset needs an owner: give --owner with an e-mail or a user id, or ownerId in the object",
		"kazan", "compliance", "asset", "create")
}

// --owner on create resolves the e-mail, case ignored, and its user id replaces the ownerId of the
// object.
func TestAssetCreateOwnerFlagReplacesOwnerID(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	api.Respond("POST "+assetsURL, http.StatusCreated, one(kast03JSON))
	in := strings.Replace(assetCreateJSON, `"name"`, `"ownerId": "`+idOwner+`", "name"`, 1)
	if _, _, err := runCLI(t, in, "kazan", "compliance", "asset", "create", "--owner", "CEO@example.com"); err != nil {
		t.Fatal(err)
	}
	want := `{"availability":"HIGH","category":"INFRASTRUCTURE","confidentiality":"HIGH","integrity":"HIGH",` +
		`"name":"AKS production cluster","ownerId":"` + idCEO + `"}`
	if body := api.Request("POST " + assetsURL).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

// A user id is sent as it is, without reading the members.
func TestAssetCreateOwnerFlagTakesAUserID(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("POST "+assetsURL, http.StatusCreated, one(kast03JSON))
	if _, _, err := runCLI(t, assetCreateJSON, "kazan", "compliance", "asset", "create", "--owner", idCEO); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("POST " + assetsURL).Body; !strings.Contains(body, `"ownerId":"`+idCEO+`"`) {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

// An e-mail no member has exits 2 and nothing is written.
func TestAssetCreateUnknownOwnerWritesNothing(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	_, _, err := runCLI(t, assetCreateJSON, "kazan", "compliance", "asset", "create", "--owner", "nobody@example.com")
	if err == nil || client.ExitCode(err) != 2 ||
		!strings.Contains(err.Error(), `--owner: no member of the organization matches "nobody@example.com"`) {
		t.Errorf("err = %v", err)
	}
	assertOnlyReads(t, api.Calls())
}

// --owner alone with the version changes the owner and sends every other field as stored, without
// the read-only owner object.
func TestAssetUpdateOwnerFlagWithOnlyTheVersion(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(kast03JSON))
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	api.Respond("PUT "+assetsURL+"/"+idKAST03, http.StatusOK, one(kast03JSON))
	if _, _, err := runCLI(t, `{"version": 5}`, "kazan", "compliance", "asset", "update", "KAST-03", "--owner", "ceo@example.com"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + assetsURL + "/" + idKAST03).Body
	for _, s := range []string{`"ownerId":"` + idCEO + `"`, `"name":"AKS production cluster"`, `"availability":"HIGH"`, `"version":5`} {
		if !strings.Contains(body, s) {
			t.Errorf("body lacks %s: %s", s, body)
		}
	}
	if strings.Contains(body, `"owner":`) || strings.Contains(body, `"ownerPositions"`) {
		t.Errorf("body carries the read-only owner: %s", body)
	}
}

// An ownerId in the object goes to the API as given; the stored owner already set sends nothing.
func TestAssetUpdateOwnerIDFromStdin(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(kast03JSON))
	out, _, err := runCLI(t, `{"version": 5, "ownerId": "`+idOwner+`"}`, "kazan", "compliance", "asset", "update", "KAST-03")
	if err != nil || !strings.HasPrefix(out, "Nothing to update") {
		t.Fatalf("out %q err %v", out, err)
	}
	assertOnlyReads(t, api.Calls())

	api.Respond("PUT "+assetsURL+"/"+idKAST03, http.StatusOK, one(kast03JSON))
	if _, _, err := runCLI(t, `{"version": 5, "ownerId": "`+idCEO+`"}`, "kazan", "compliance", "asset", "update", "KAST-03"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("PUT " + assetsURL + "/" + idKAST03).Body; !strings.Contains(body, `"ownerId":"`+idCEO+`"`) {
		t.Errorf("body = %s", body)
	}
}

// --owner on list takes an e-mail, matched against the members, and the list is asked for that
// user's id; the OWNER column names the owner, "-" for a find without one.
func TestAssetListOwnerResolvesAnEmailToTheUserID(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	api.Respond("GET "+assetsURL+"?amount=25&ownerId="+idOwner+"&page=1", http.StatusOK, data(cloudJSON, foundJSON))
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list", "--owner", "CISO@example.com")
	if err != nil {
		t.Fatal(err)
	}
	lines := strings.Split(out, "\n")
	if !strings.Contains(lines[0], "CATEGORY             OWNER          C ") ||
		!strings.Contains(lines[1], "THIRD_PARTY_SERVICE  Merthan Tukus  HIGH") ||
		!strings.Contains(lines[2], "INFRASTRUCTURE       -              -") {
		t.Errorf("out =\n%s", out)
	}
}

// A user id is sent as it is; an e-mail no member has exits 2 before the assets are read.
func TestAssetListOwnerTakesAUserIDAndRefusesAnUnknownEmail(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL+"?amount=25&ownerId="+idCEO+"&page=1", http.StatusOK, data())
	out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list", "--owner", idCEO)
	if err != nil || out != "No assets found.\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}

	api = newAPI(t)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	_, _, err = runCLI(t, "", "kazan", "compliance", "asset", "list", "--owner", "nobody@example.com")
	if err == nil || client.ExitCode(err) != 2 ||
		!strings.Contains(err.Error(), `--owner: no member of the organization matches "nobody@example.com"`) {
		t.Errorf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

// asset get names the owner and lists the owner's positions, or "-" when none is set.
func TestAssetGetPrintsTheOwnerAndPositions(t *testing.T) {
	for positions, want := range map[string]string{`["CISO","DPO"]`: "CISO,DPO", `[]`: "-"} {
		api := newAPI(t)
		asset := strings.Replace(aksJSON, `"ownerPositions":["CISO"]`, `"ownerPositions":`+positions, 1)
		serveItem(api, assetsURL, "KAST-03", idAKS, asset)
		out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "get", "KAST-03")
		if err != nil {
			t.Fatal(err)
		}
		for _, s := range []string{"Owner:           Merthan Tukus\n", "Position:        " + want + "\n"} {
			if !strings.Contains(out, s) {
				t.Errorf("positions %s: out lacks %q:\n%s", positions, s, out)
			}
		}
	}
}

// An unknown owner of an IN_SCOPE review exits 2 before any asset is read or reviewed.
func TestAssetReviewUnknownOwnerWritesNothing(t *testing.T) {
	api := reviewAPI(t)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	_, _, err := runCLI(t, "", "kazan", "compliance", "asset", "review", idFound, "--in-scope",
		"--owner", "nobody@example.com", "--yes")
	if err == nil || client.ExitCode(err) != 2 ||
		!strings.Contains(err.Error(), `--owner: no member of the organization matches "nobody@example.com"`) {
		t.Errorf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}
