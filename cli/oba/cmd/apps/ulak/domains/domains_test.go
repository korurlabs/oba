package domains

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	emailPolicyPath = "/organizations/" + clitest.OrgIDAcme + "/email-policy"
	policyJSON      = `{"data":{"allowedDomains":["fepatex.nl","korur.com"],"guestPolicy":"ANY_DOMAIN"}}`
	updatedJSON     = `{"data":{"allowedDomains":["fepatex.nl","korur.com"],"guestPolicy":"NO_GUESTS"}}`
)

func TestDomainsGetPrintsTable(t *testing.T) {
	api := newDomainsAPI(t)
	api.Respond("GET "+emailPolicyPath, http.StatusOK, policyJSON)
	out, _, err := runCLI(t, "", "ulak", "domains", "get")
	if err != nil {
		t.Fatal(err)
	}
	if out != "ALLOWED DOMAINS  fepatex.nl, korur.com\nGUEST POLICY     ANY_DOMAIN\n" {
		t.Errorf("out = %q", out)
	}
	if got := api.Request("GET " + emailPolicyPath).Org; got != clitest.OrgIDAcme {
		t.Errorf("organization header = %q", got)
	}
}

func TestDomainsGetWithoutRulePrintsAnyDomain(t *testing.T) {
	api := newDomainsAPI(t)
	api.Respond("GET "+emailPolicyPath, http.StatusOK, `{"data":{"allowedDomains":[],"guestPolicy":"ANY_DOMAIN"}}`)
	out, _, err := runCLI(t, "", "ulak", "domains", "get")
	if err != nil || !strings.HasPrefix(out, "ALLOWED DOMAINS  any domain\n") {
		t.Errorf("out = %q, err = %v", out, err)
	}
}

func TestDomainsGetJSONIsTheAPIData(t *testing.T) {
	api := newDomainsAPI(t)
	api.Respond("GET "+emailPolicyPath, http.StatusOK, policyJSON)
	out, err := runJSON(t, "", "ulak", "domains", "get")
	if err != nil || !strings.Contains(out, `"guestPolicy": "ANY_DOMAIN"`) || !strings.Contains(out, `"korur.com"`) {
		t.Errorf("json = %s, err = %v", out, err)
	}
}

func TestDomainsUpdateMergesTheGivenKeysOverTheRule(t *testing.T) {
	api := newDomainsAPI(t)
	api.Respond("GET "+emailPolicyPath, http.StatusOK, policyJSON)
	api.Respond("PUT "+emailPolicyPath, http.StatusOK, updatedJSON)
	out, _, err := runCLI(t, `{"guestPolicy":"NO_GUESTS"}`, "ulak", "domains", "update")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(out, "Updated the e-mail rule of Acme\n") || !strings.Contains(out, "GUEST POLICY     NO_GUESTS") {
		t.Errorf("out = %q", out)
	}
	put := api.Request("PUT " + emailPolicyPath)
	if put.Body != `{"allowedDomains":["fepatex.nl","korur.com"],"guestPolicy":"NO_GUESTS"}` || put.Org != clitest.OrgIDAcme {
		t.Errorf("body = %s, organization header = %q", put.Body, put.Org)
	}
}

func TestDomainsUpdateEmptyListIsSentAsAnArray(t *testing.T) {
	api := newDomainsAPI(t)
	api.Respond("GET "+emailPolicyPath, http.StatusOK, policyJSON)
	api.Respond("PUT "+emailPolicyPath, http.StatusOK, `{"data":{"allowedDomains":[],"guestPolicy":"ANY_DOMAIN"}}`)
	if _, _, err := runCLI(t, `{"allowedDomains":[]}`, "ulak", "domains", "update"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("PUT " + emailPolicyPath).Body; body != `{"allowedDomains":[],"guestPolicy":"ANY_DOMAIN"}` {
		t.Errorf("body = %s", body)
	}
}

func TestDomainsUpdateJSONIsThePutData(t *testing.T) {
	api := newDomainsAPI(t)
	api.Respond("GET "+emailPolicyPath, http.StatusOK, policyJSON)
	api.Respond("PUT "+emailPolicyPath, http.StatusOK, updatedJSON)
	out, err := runJSON(t, `{"guestPolicy":"NO_GUESTS"}`, "ulak", "domains", "update")
	if err != nil || !strings.Contains(out, `"guestPolicy": "NO_GUESTS"`) || strings.Contains(out, "ANY_DOMAIN") {
		t.Errorf("json = %s, err = %v", out, err)
	}
}

func TestDomainsUpdateEqualRuleSendsNoPut(t *testing.T) {
	api := newDomainsAPI(t)
	api.Respond("GET "+emailPolicyPath, http.StatusOK, policyJSON)
	out, _, err := runCLI(t, `{"allowedDomains":["korur.com","fepatex.nl"]}`, "ulak", "domains", "update")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Nothing to update: the e-mail rule already has these values.\n" {
		t.Errorf("out = %q", out)
	}
	assertNoPut(t, api)
}

func TestDomainsUpdateRefusals(t *testing.T) {
	tests := []struct {
		name, stdin, want string
		terminal          bool
	}{
		{"empty object", `{}`, "Nothing to update.", false},
		{"unknown key", `{"allowedDomain":["korur.com"]}`, `unknown field "allowedDomain". Did you mean "allowedDomains"?`, false},
		{"domains not a list", `{"allowedDomains":"korur.com"}`, `allowedDomains must be a JSON array of strings`, false},
		{"domains null", `{"allowedDomains":null}`, `allowedDomains must be a JSON array of strings`, false},
		{"guest policy not a string", `{"guestPolicy":["NO_GUESTS"]}`, `guestPolicy must be a JSON string`, false},
		{"no stdin", ``, "no JSON on stdin; pass one JSON object, as 'oba ulak domains update --help' shows", true},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newDomainsAPI(t)
			api.Respond("GET "+emailPolicyPath, http.StatusOK, policyJSON)
			clitest.FakeTerminal(t, &stdinIsTerminal, tt.terminal)
			_, _, err := runCLI(t, tt.stdin, "ulak", "domains", "update")
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			assertNoPut(t, api)
		})
	}
}

func TestDomainsUpdateUnknownKeyReadsNothing(t *testing.T) {
	api := newDomainsAPI(t)
	if _, _, err := runCLI(t, `{"guests":"NO_GUESTS"}`, "ulak", "domains", "update"); err == nil {
		t.Fatal("no error")
	}
	for _, call := range api.Calls() {
		if strings.Contains(call, emailPolicyPath) {
			t.Errorf("calls = %v", api.Calls())
		}
	}
}

func TestDomainsRefuseAnArgument(t *testing.T) {
	for _, args := range [][]string{{"ulak", "domains", "get", "korur.com"}, {"ulak", "domains", "update", "korur.com"}} {
		api := newDomainsAPI(t)
		if _, _, err := runCLI(t, `{"guestPolicy":"NO_GUESTS"}`, args...); err == nil {
			t.Errorf("%v: no error", args)
		}
		if got := api.Calls(); len(got) != 0 {
			t.Errorf("%v: calls = %v", args, got)
		}
	}
}

func TestDomainsUpdateRefusedByTheAPI(t *testing.T) {
	tests := []struct {
		name       string
		status     int
		body, code string
	}{
		{"below admin", http.StatusForbidden, `{"error":{"code":"ORG_SEC_003","message":"Insufficient organization role"}}`, "ORG_SEC_003"},
		{"restricted without domains", http.StatusUnprocessableEntity, `{"error":{"code":"ORG_VAL_008","message":"Choose at least one allowed domain before restricting guests."}}`, "ORG_VAL_008"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newDomainsAPI(t)
			api.Respond("GET "+emailPolicyPath, http.StatusOK, policyJSON)
			api.Respond("PUT "+emailPolicyPath, tt.status, tt.body)
			_, _, err := runCLI(t, `{"allowedDomains":[],"guestPolicy":"NO_GUESTS"}`, "ulak", "domains", "update")
			if err == nil || !strings.Contains(err.Error(), tt.code) || client.ExitCode(err) == 0 {
				t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
			}
		})
	}
}

func assertNoPut(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "PUT ") {
			t.Errorf("calls = %v", api.Calls())
		}
	}
}
