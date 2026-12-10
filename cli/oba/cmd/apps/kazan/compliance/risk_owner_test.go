package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// --owner takes an e-mail, matched against the organization's members, and the list is asked for
// that user's id; the table names the owner and the owner's positions, comma-separated, blank when
// none is set.
func TestRiskListOwnerResolvesAnEmailToTheUserID(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	twoPositions := strings.Replace(krsk01JSON, `"ownerPositions":["CISO"]`, `"ownerPositions":["CISO","DPO"]`, 1)
	noPosition := strings.Replace(krsk07JSON, `"ownerPositions":["CISO"]`, `"ownerPositions":[]`, 1)
	api.Respond("GET "+risksURL+"?ownerId="+idOwner, http.StatusOK, data(twoPositions, noPosition))
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "list", "--owner", "CISO@example.com")
	if err != nil {
		t.Fatal(err)
	}
	lines := strings.Split(out, "\n")
	if !strings.Contains(lines[0], "OWNER          POSITION  ASSETS") ||
		!strings.Contains(lines[1], "Merthan Tukus  CISO,DPO  KAST-03") ||
		!strings.Contains(lines[2], "Merthan Tukus            KAST-03") {
		t.Errorf("out =\n%s", out)
	}
}

// A user id is sent as it is, without reading the members.
func TestRiskListOwnerTakesAUserID(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+risksURL+"?ownerId="+idCEO, http.StatusOK, data())
	out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "list", "--owner", idCEO)
	if err != nil || out != "No risks found.\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

// An e-mail no member has exits 2 before the risks are read.
func TestRiskListOwnerUnknownEmailIsNotFound(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	_, _, err := runCLI(t, "", "kazan", "compliance", "risk", "list", "--owner", "nobody@example.com")
	if err == nil || client.ExitCode(err) != 2 ||
		!strings.Contains(err.Error(), `--owner: no member of the organization matches "nobody@example.com"`) {
		t.Errorf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

// risk get names the owner and lists the owner's positions, or "-" when none is set.
func TestRiskGetPrintsTheOwnerAndPositions(t *testing.T) {
	for positions, want := range map[string]string{`["CISO","DPO"]`: "CISO,DPO", `[]`: "-"} {
		api := newAPI(t)
		risk := strings.Replace(krsk07JSON, `"ownerPositions":["CISO"]`, `"ownerPositions":`+positions, 1)
		serveItem(api, risksURL, "KRSK-07", idKRSK07, risk)
		out, _, err := runCLI(t, "", "kazan", "compliance", "risk", "get", "KRSK-07")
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

// --owner on create resolves the e-mail and its user id replaces the ownerId of the object.
func TestRiskCreateOwnerFlagReplacesOwnerID(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	api.Respond("POST "+risksURL, http.StatusCreated, one(krsk07JSON))
	in := `{"title": "Single source", "ownerId": "` + idOwner + `", "likelihood": 4, "impact": 4, "treatment": "REDUCTION",
	  "status": "OPEN", "approval": "DRAFT", "assetIds": ["` + idKAST03 + `"]}`
	if _, _, err := runCLI(t, in, "kazan", "compliance", "risk", "create", "--owner", "ceo@example.com"); err != nil {
		t.Fatal(err)
	}
	want := `{"approval":"DRAFT","assetIds":["` + idKAST03 + `"],"impact":4,"likelihood":4,` +
		`"ownerId":"` + idCEO + `","status":"OPEN","title":"Single source","treatment":"REDUCTION"}`
	if body := api.Request("POST " + risksURL).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

// --owner alone with the version changes the owner and sends every other field as stored.
func TestRiskUpdateOwnerFlagWithOnlyTheVersion(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	api.Respond("PUT "+risksURL+"/"+idKRSK07, http.StatusOK, one(krsk07JSON))
	if _, _, err := runCLI(t, `{"version": 4}`, "kazan", "compliance", "risk", "update", "KRSK-07", "--owner", "ceo@example.com"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + risksURL + "/" + idKRSK07).Body
	for _, s := range []string{`"ownerId":"` + idCEO + `"`, `"approval":"APPROVED"`, `"likelihood":4`, `"version":4`} {
		if !strings.Contains(body, s) {
			t.Errorf("body lacks %s: %s", s, body)
		}
	}
	if strings.Contains(body, `"owner":`) || strings.Contains(body, `"ownerPositions"`) {
		t.Errorf("body carries the read-only owner: %s", body)
	}
}

// An ownerId in the object goes to the API as given; the stored owner already set sends nothing.
func TestRiskUpdateOwnerIDFromStdin(t *testing.T) {
	api := newWriteAPI(t)
	serveItem(api, risksURL, "KRSK-07", idKRSK07, krsk07JSON)
	out, _, err := runCLI(t, `{"version": 4, "ownerId": "`+idOwner+`"}`, "kazan", "compliance", "risk", "update", "KRSK-07")
	if err != nil || !strings.HasPrefix(out, "Nothing to update") {
		t.Fatalf("out %q err %v", out, err)
	}
	assertOnlyReads(t, api.Calls())

	api.Respond("PUT "+risksURL+"/"+idKRSK07, http.StatusOK, one(krsk07JSON))
	if _, _, err := runCLI(t, `{"version": 4, "ownerId": "`+idCEO+`"}`, "kazan", "compliance", "risk", "update", "KRSK-07"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("PUT " + risksURL + "/" + idKRSK07).Body; !strings.Contains(body, `"ownerId":"`+idCEO+`"`) {
		t.Errorf("body = %s", body)
	}
}
