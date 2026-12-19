package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// policyCreateJSON is a policy create object without its owner.
const policyCreateJSON = `{"title": "Access control policy", "body": "Text", "controlIds": []}`

// A policy without --owner or ownerId is refused before any write.
func TestPolicyCreateWithoutAnOwnerIsRefused(t *testing.T) {
	assertWriteRefused(t, policyCreateJSON, "a policy needs an owner: give --owner with an e-mail or a user id, or ownerId in the object",
		"kazan", "compliance", "policy", "create")
}

// --owner on create resolves the e-mail, case ignored, and its user id replaces the ownerId of the
// object.
func TestPolicyCreateOwnerFlagReplacesOwnerID(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	api.Respond("POST "+policiesURL, http.StatusCreated, one(kpol07JSON))
	in := strings.Replace(policyCreateJSON, `"title"`, `"ownerId": "`+idOwner+`", "title"`, 1)
	if _, _, err := runCLI(t, in, "kazan", "compliance", "policy", "create", "--owner", "CEO@example.com"); err != nil {
		t.Fatal(err)
	}
	want := `{"body":"Text","controlIds":[],"ownerId":"` + idCEO + `","title":"Access control policy"}`
	if body := api.Request("POST " + policiesURL).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

// A user id is sent as it is, without reading the members.
func TestPolicyCreateOwnerFlagTakesAUserID(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("POST "+policiesURL, http.StatusCreated, one(kpol07JSON))
	if _, _, err := runCLI(t, policyCreateJSON, "kazan", "compliance", "policy", "create", "--owner", idCEO); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("POST " + policiesURL).Body; !strings.Contains(body, `"ownerId":"`+idCEO+`"`) {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

// An e-mail no member has exits 2 and nothing is written.
func TestPolicyCreateUnknownOwnerWritesNothing(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	_, _, err := runCLI(t, policyCreateJSON, "kazan", "compliance", "policy", "create", "--owner", "nobody@example.com")
	if err == nil || client.ExitCode(err) != 2 ||
		!strings.Contains(err.Error(), `--owner: no member of the organization matches "nobody@example.com"`) {
		t.Errorf("err = %v", err)
	}
	assertOnlyReads(t, api.Calls())
}

// --owner alone with the version changes the owner and sends every other field as stored, without
// the read-only owner object.
func TestPolicyUpdateOwnerFlagWithOnlyTheVersion(t *testing.T) {
	api := newWriteAPI(t)
	servePolicy(api)
	api.Respond("GET "+membersURL, http.StatusOK, membersJSON)
	api.Respond("PUT "+kpol07Route, http.StatusOK, one(kpol07JSON))
	if _, _, err := runCLI(t, `{"version": 3}`, "kazan", "compliance", "policy", "update", "KPOL-07", "--owner", "ceo@example.com"); err != nil {
		t.Fatal(err)
	}
	want := `{"body":"## Purpose\n\nOnly who needs it gets in.","controlIds":["` + idMFA + `"],"ownerId":"` + idCEO + `",` +
		`"title":"Access control policy","version":3}`
	if body := api.Request("PUT " + kpol07Route).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

// The stored owner named again by --owner changes nothing, so no PUT is sent.
func TestPolicyUpdateSameOwnerSendsNoPut(t *testing.T) {
	api := newWriteAPI(t)
	servePolicy(api)
	out, _, err := runCLI(t, `{"version": 3}`, "kazan", "compliance", "policy", "update", "KPOL-07", "--owner", idOwner)
	if err != nil || !strings.HasPrefix(out, "Nothing to update") {
		t.Fatalf("out %q err %v", out, err)
	}
	assertOnlyReads(t, api.Calls())
}
