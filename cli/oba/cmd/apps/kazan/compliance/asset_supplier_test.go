package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const (
	supplierCandidatesURL = assetsURL + "/supplier-candidates"
	idMicrosoft           = "5c000000-0000-4000-8000-000000000001"
	idAcme                = "5c000000-0000-4000-8000-000000000002"
	idACME                = "5c000000-0000-4000-8000-000000000003"
	idMicrosoft2          = "5c000000-0000-4000-8000-000000000004"
	// suppliersJSON holds two suppliers whose names differ only in case, so a name with case
	// ignored is ambiguous while each exact spelling names one.
	suppliersJSON = `{"data":[{"id":"` + idAcme + `","name":"Acme"},{"id":"` + idACME + `","name":"ACME"},` +
		`{"id":"` + idMicrosoft + `","name":"Microsoft"}]}`
	microsoftJSON = `"supplier":{"id":"` + idMicrosoft + `","name":"Microsoft"},`
)

// withSupplier is an asset fixture that names Microsoft as its supplier.
func withSupplier(item string) string {
	return strings.Replace(item, `"location":`, microsoftJSON+`"location":`, 1)
}

// --supplier on create matches the name with case ignored, and the id replaces any supplierId of
// the object. The lookup is the only other call.
func TestAssetCreateSupplierFlagResolvesAName(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+supplierCandidatesURL, http.StatusOK, suppliersJSON)
	api.Respond("POST "+assetsURL, http.StatusCreated, one(kast03JSON))
	in := strings.Replace(assetCreateJSON, `"name"`, `"ownerId": "`+idOwner+`", "supplierId": "`+idAcme+`", "name"`, 1)
	if _, _, err := runCLI(t, in, "kazan", "compliance", "asset", "create", "--supplier", "microsoft"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("POST " + assetsURL).Body; !strings.Contains(body, `"supplierId":"`+idMicrosoft+`"`) {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); len(calls) != 2 || calls[0] != "GET "+supplierCandidatesURL {
		t.Errorf("calls = %v", calls)
	}
}

// An exact spelling names one of two suppliers that differ only in case, and an id names its row.
func TestAssetCreateSupplierFlagTakesTheExactNameAndAnID(t *testing.T) {
	for ref, want := range map[string]string{"ACME": idACME, "Acme": idAcme, strings.ToUpper(idMicrosoft): idMicrosoft} {
		api := newWriteAPI(t)
		api.Respond("GET "+supplierCandidatesURL, http.StatusOK, suppliersJSON)
		api.Respond("POST "+assetsURL, http.StatusCreated, one(kast03JSON))
		if _, _, err := runCLI(t, assetCreateJSON, "kazan", "compliance", "asset", "create", "--owner", idOwner,
			"--supplier", ref); err != nil {
			t.Fatal(err)
		}
		if body := api.Request("POST " + assetsURL).Body; !strings.Contains(body, `"supplierId":"`+want+`"`) {
			t.Errorf("%s: body = %s", ref, body)
		}
	}
}

// No match, a partial name, an unknown id and a name two suppliers share, exactly or with case
// ignored, are refused before any write; the ambiguous name lists the ids.
func TestAssetCreateSupplierFlagRefusesNoMatchAndSeveral(t *testing.T) {
	twoMicrosoftsJSON := `{"data":[{"id":"` + idMicrosoft + `","name":"Microsoft"},{"id":"` + idMicrosoft2 +
		`","name":"Microsoft"}]}`
	cases := []struct {
		ref, suppliers, want string
		notFound             bool
	}{
		{"Micro", suppliersJSON, `--supplier: supplier "Micro" not found in this organization`, true},
		{"5c000000-0000-4000-8000-000000000099", suppliersJSON,
			`--supplier: supplier "5c000000-0000-4000-8000-000000000099" not found`, true},
		{"acme", suppliersJSON, `--supplier: 2 suppliers are named "acme"; pass the supplier id instead:` + "\n  " +
			idAcme + "  Acme\n  " + idACME + "  ACME", false},
		{"Microsoft", twoMicrosoftsJSON, `--supplier: 2 suppliers are named "Microsoft"; pass the supplier id instead:` +
			"\n  " + idMicrosoft + "  Microsoft\n  " + idMicrosoft2 + "  Microsoft", false},
	}
	for _, tc := range cases {
		api := newWriteAPI(t)
		api.Respond("GET "+supplierCandidatesURL, http.StatusOK, tc.suppliers)
		_, _, err := runCLI(t, assetCreateJSON, "kazan", "compliance", "asset", "create", "--owner", idOwner, "--supplier", tc.ref)
		if err == nil || !strings.Contains(err.Error(), tc.want) {
			t.Errorf("%s: err = %v", tc.ref, err)
		}
		if tc.notFound && client.ExitCode(err) != 2 {
			t.Errorf("%s: exit %d, want 2", tc.ref, client.ExitCode(err))
		}
		assertOnlyReads(t, api.Calls())
	}
}

// An update that names no supplier sends the stored one back, since the PUT replaces every field.
func TestAssetUpdateKeepsTheStoredSupplier(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(withSupplier(kast03JSON)))
	api.Respond("PUT "+assetsURL+"/"+idKAST03, http.StatusOK, one(kast03JSON))
	if _, _, err := runCLI(t, `{"version": 5, "availability": "MEDIUM"}`, "kazan", "compliance", "asset", "update", "KAST-03"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + assetsURL + "/" + idKAST03).Body
	if !strings.Contains(body, `"supplierId":"`+idMicrosoft+`"`) || strings.Contains(body, `"supplier":`) {
		t.Errorf("body = %s", body)
	}
}

// --supplier none with only the version clears the supplier without reading the candidates; a
// supplier already absent sends nothing.
func TestAssetUpdateSupplierNoneClearsIt(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(withSupplier(kast03JSON)))
	api.Respond("PUT "+assetsURL+"/"+idKAST03, http.StatusOK, one(kast03JSON))
	if _, _, err := runCLI(t, `{"version": 5}`, "kazan", "compliance", "asset", "update", "KAST-03", "--supplier", "None"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("PUT " + assetsURL + "/" + idKAST03).Body; !strings.Contains(body, `"supplierId":null`) {
		t.Errorf("body = %s", body)
	}
	if calls := api.Calls(); len(calls) != 2 {
		t.Errorf("calls = %v", calls)
	}

	api = newWriteAPI(t)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(kast03JSON))
	out, _, err := runCLI(t, `{"version": 5}`, "kazan", "compliance", "asset", "update", "KAST-03", "--supplier", "none")
	if err != nil || !strings.HasPrefix(out, "Nothing to update") {
		t.Fatalf("out %q err %v", out, err)
	}
	assertOnlyReads(t, api.Calls())
}

// --supplier with only the version sets the resolved supplier.
func TestAssetUpdateSupplierFlagSetsIt(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("GET "+supplierCandidatesURL, http.StatusOK, suppliersJSON)
	api.Respond("GET "+assetsURL+"?key=KAST-03", http.StatusOK, data(kast03JSON))
	api.Respond("PUT "+assetsURL+"/"+idKAST03, http.StatusOK, one(withSupplier(kast03JSON)))
	if _, _, err := runCLI(t, `{"version": 5}`, "kazan", "compliance", "asset", "update", "KAST-03", "--supplier", "Microsoft"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("PUT " + assetsURL + "/" + idKAST03).Body; !strings.Contains(body, `"supplierId":"`+idMicrosoft+`"`) {
		t.Errorf("body = %s", body)
	}
}

// list --supplier none asks for the assets without a supplier; a name is resolved to the id.
func TestAssetListSupplierFilter(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+assetsURL+"?amount=25&hasSupplier=false&page=1", http.StatusOK, data())
	if out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list", "--supplier", "NONE"); err != nil || out != "No assets found.\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}

	api = newAPI(t)
	api.Respond("GET "+supplierCandidatesURL, http.StatusOK, suppliersJSON)
	api.Respond("GET "+assetsURL+"?amount=25&page=1&supplierId="+idMicrosoft, http.StatusOK, data(withSupplier(cloudJSON)))
	if _, _, err := runCLI(t, "", "kazan", "compliance", "asset", "list", "--supplier", "microsoft"); err != nil {
		t.Fatal(err)
	}
}

// asset get prints the supplier's name, or "-" without one.
func TestAssetGetPrintsTheSupplier(t *testing.T) {
	for item, want := range map[string]string{withSupplier(aksJSON): "Microsoft", aksJSON: "-"} {
		api := newAPI(t)
		serveItem(api, assetsURL, "KAST-03", idAKS, item)
		out, _, err := runCLI(t, "", "kazan", "compliance", "asset", "get", "KAST-03")
		if err != nil {
			t.Fatal(err)
		}
		if !strings.Contains(out, "Position:        CISO\nSupplier:        "+want+"\n") {
			t.Errorf("out lacks supplier %s:\n%s", want, out)
		}
	}
}

// An import update has no supplier column and keeps the stored supplier.
func TestAssetImportUpdateKeepsTheSupplier(t *testing.T) {
	api := newAPI(t)
	stored := withSupplier(noted(strings.TrimSuffix(aksJSON, "}")+`,"version":3}`, "BM-03"))
	api.Respond("GET "+assetsURL, http.StatusOK, data(stored))
	api.Respond("PUT "+assetsURL+"/"+idAKS, http.StatusOK, one(stored))
	path := writeFile(t, "assets.csv", assetCSVHeader+
		"BM-03,AKS production cluster,Infrastructure,"+idOwner+",Azure West Europe,High,High,Medium,High\n")
	if _, _, err := runCLI(t, "", "kazan", "compliance", "asset", "import", path, "--yes"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("PUT " + assetsURL + "/" + idAKS).Body; !strings.Contains(body, `"supplierId":"`+idMicrosoft+`"`) {
		t.Errorf("body = %s", body)
	}
}
