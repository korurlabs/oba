package ticket

import (
	"errors"
	"net/http"
	"reflect"
	"strings"
	"testing"
	"time"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

const (
	idKAST03  = "a5000000-0000-4000-8000-000000000003"
	idKAST04  = "a5000000-0000-4000-8000-000000000004"
	assetsURL = "/kazan/compliance/assets"
	createURL = "POST /kazan/boards/" + idOps + "/tickets"

	// storedExpiration is the expiration of an EXPIRATION OPS-42 as the detail returns it.
	storedExpiration = `{"type":"CERTIFICATE","expiresAt":"2099-03-31T21:59:59Z","firstReminderDays":90,` +
		`"renewalMonths":12,"assetId":"` + idKAST03 + `","assetKey":"KAST-03","assetName":"Wildcard TLS",` +
		`"previousTicketId":null,"previousTicketKey":null,"nextTicketId":null,"nextTicketKey":null}`
)

// expirationDoc is ticketDoc of an API that takes the expiration of an EXPIRATION ticket.
var expirationDoc = strings.NewReplacer(
	`"drill":{"$ref":"#/components/schemas/TicketDrillRequest"}`,
	`"drill":{"$ref":"#/components/schemas/TicketDrillRequest"},"expiration":{"$ref":"#/components/schemas/TicketExpirationRequest"}`,
	`"TicketDrillRequest":{`,
	`"TicketExpirationRequest":{"type":"object","required":["type","expiresAt","firstReminderDays"],"properties":{`+
		`"type":{"type":"string","enum":["CERTIFICATE","DOMAIN","CREDENTIAL","SUBSCRIPTION","LICENSE","CONTRACT","WARRANTY","OTHER"]},`+
		`"expiresAt":{"type":"string","format":"date-time"},"firstReminderDays":{"type":"integer"},`+
		`"renewalMonths":{"type":"integer"},"assetId":{"type":"string","format":"uuid"}}},"TicketDrillRequest":{`,
).Replace(ticketDoc)

// newExpirationAPI is newTicketAPI serving expirationDoc.
func newExpirationAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	api := newTicketAPI(t)
	api.Respond("GET /v3/api-docs", http.StatusOK, expirationDoc)
	return api
}

// expirationObject is the JSON object of an EXPIRATION create whose expiration is expiration, a
// JSON value.
func expirationObject(expiration string) string {
	return `{"title":"Renew TLS","type":"EXPIRATION","priority":"HIGH","status":"TODO","missionRank":"S","expiration":` +
		expiration + `}`
}

const validExpiration = `{"type":"CERTIFICATE","expiresAt":"2027-03-31T23:59:59+02:00","firstReminderDays":90}`

// assetLookup serves the exact key lookup of KAST-03.
func assetLookup(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	respondKey(t, api, assetsURL, "KAST-03", `{"data":[{"id":"`+idKAST03+`","key":"KAST-03","name":"Wildcard TLS"}],`+
		`"pagination":{"currentPage":1,"last":true}}`)
}

// expirationDetail is the detail of OPS-42 as an EXPIRATION ticket with expiration, a JSON value.
func expirationDetail(expiration string) string {
	return plainDetail(`,"type":"EXPIRATION","expiration":` + expiration)
}

func TestCreateExpirationResolvesTheAssetAndSendsTheExpiration(t *testing.T) {
	api := newExpirationAPI(t)
	assetLookup(t, api)
	respondCreated(api)
	if _, _, err := createTicket(t, expirationObject(`{"type":"DOMAIN","expiresAt":"2027-03-31T21:59:59Z",`+
		`"firstReminderDays":30,"renewalMonths":null}`), "--asset", "KAST-03"); err != nil {
		t.Fatal(err)
	}
	want := map[string]any{"type": "DOMAIN", "expiresAt": "2027-03-31T21:59:59Z", "firstReminderDays": float64(30),
		"renewalMonths": nil, "assetId": idKAST03}
	if got := bodyOf(t, api, createURL)["expiration"]; !reflect.DeepEqual(got, want) {
		t.Errorf("expiration = %v\nwant         %v", got, want)
	}
	wantCalls := []string{"GET " + assetsURL, "GET /kazan/boards/" + idOps + "/backlog", createURL}
	if calls := api.Calls(); !reflect.DeepEqual(calls, wantCalls) {
		t.Errorf("calls = %v", calls)
	}
}

func TestCreateSendsExpiresAtInUTC(t *testing.T) {
	api := newExpirationAPI(t)
	respondCreated(api)
	if _, _, err := createTicket(t, expirationObject(validExpiration)); err != nil {
		t.Fatal(err)
	}
	expiration, _ := bodyOf(t, api, createURL)["expiration"].(map[string]any)
	if got := expiration["expiresAt"]; got != "2027-03-31T21:59:59Z" {
		t.Errorf("expiresAt = %v, want 2027-03-31T21:59:59Z", got)
	}
}

func TestCreateWithUnknownAssetExitsTwoAndCreatesNothing(t *testing.T) {
	api := newExpirationAPI(t)
	respondKey(t, api, assetsURL, "KAST-99", `{"data":[],"pagination":{"currentPage":1,"last":true}}`)
	_, _, err := createTicket(t, expirationObject(validExpiration), "--asset", "KAST-99")
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "asset KAST-99 not found in this organization") {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
	noWrite(t, api)
}

func TestCreateExpirationRefusalsMakeNoCall(t *testing.T) {
	tests := []struct {
		name, object string
		flags        []string
		want         string
	}{
		{"EXPIRATION without expiration", strings.Replace(newTicket("x", ""), `"BUG"`, `"EXPIRATION"`, 1), nil,
			`an EXPIRATION ticket needs "expiration" with its "type", "expiresAt" and "firstReminderDays"`},
		{"EXPIRATION with null expiration", expirationObject("null"), nil, `an EXPIRATION ticket needs "expiration"`},
		{"expiration on a BUG", newTicket("x", `,"expiration":`+validExpiration), nil,
			`"expiration" and --asset apply only to "type": "EXPIRATION"`},
		{"asset on a BUG", newTicket("x", ""), []string{"--asset", "KAST-03"}, `"expiration" and --asset apply only to "type": "EXPIRATION"`},
		{"without type", expirationObject(`{"expiresAt":"2027-03-31T21:59:59Z","firstReminderDays":90}`), nil,
			`"expiration.type" is required: CERTIFICATE, DOMAIN, CREDENTIAL, SUBSCRIPTION, LICENSE, CONTRACT, WARRANTY or OTHER`},
		{"type not in the API's spelling", expirationObject(strings.Replace(validExpiration, "CERTIFICATE", "certificate", 1)), nil,
			`invalid "expiration.type" value "certificate"`},
		{"bare day", expirationObject(strings.Replace(validExpiration, "2027-03-31T23:59:59+02:00", "2027-03-31", 1)), nil,
			`"expiration.expiresAt" must be an RFC 3339 instant with Z or an offset, such as 2027-03-31T23:59:59+02:00, got "2027-03-31"`},
		{"no zone", expirationObject(strings.Replace(validExpiration, "+02:00", "", 1)), nil, `"expiration.expiresAt" must be an RFC 3339 instant`},
		{"without expiresAt", expirationObject(`{"type":"DOMAIN","firstReminderDays":90}`), nil, `"expiration.expiresAt" must be`},
		{"without firstReminderDays", expirationObject(`{"type":"DOMAIN","expiresAt":"2027-03-31T21:59:59Z"}`), nil,
			`"expiration.firstReminderDays" is required, 1 to 365 days before the expiry`},
		{"firstReminderDays 0", expirationObject(strings.Replace(validExpiration, ":90", ":0", 1)), nil, `"expiration.firstReminderDays" is required`},
		{"firstReminderDays 366", expirationObject(strings.Replace(validExpiration, ":90", ":366", 1)), nil, `"expiration.firstReminderDays" is required`},
		{"renewalMonths 121", expirationObject(strings.Replace(validExpiration, "}", `,"renewalMonths":121}`, 1)), nil,
			`"expiration.renewalMonths" must be 1 to 120, or null for a one-off expiry, got 121`},
		{"wrong JSON type", expirationObject(strings.Replace(validExpiration, ":90", `:"90"`, 1)), nil,
			`"expiration.firstReminderDays" holds a JSON string; give a int`},
		{"misspelt nested key", expirationObject(`{"type":"DOMAIN","expiresOn":"2027-03-31T21:59:59Z","firstReminderDays":90}`), nil,
			`expiration: unknown field "expiresOn". Did you mean "expiresAt"?`},
		{"asset flag beside its key", expirationObject(strings.Replace(validExpiration, "}", `,"assetId":"`+idKAST03+`"}`, 1)),
			[]string{"--asset", "KAST-03"}, "give the asset either as --asset or as expiration.assetId, not both"},
		{"empty asset flag", expirationObject(validExpiration), []string{"--asset", " "},
			`--asset is empty; give a value, or clear the asset with "expiration.assetId": null`},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newExpirationAPI(t)
			_, _, err := createTicket(t, tt.object, tt.flags...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestUpdateLaysExpirationKeysOverTheStoredExpiration(t *testing.T) {
	tests := []struct {
		name, object string
		flags        []string
		want         map[string]any
	}{
		{"one-off", `{"expiration": {"renewalMonths": null}}`, nil, map[string]any{"renewalMonths": nil}},
		{"unlink the asset", `{"expiration": {"assetId": null, "firstReminderDays": 60}}`, nil,
			map[string]any{"assetId": nil, "firstReminderDays": float64(60)}},
		{"asset flag", `{}`, []string{"--asset", "KAST-04"}, map[string]any{"assetId": idKAST04}},
		{"expiry with an offset", `{"expiration": {"expiresAt": "2100-01-01T01:00:00+01:00"}}`, nil,
			map[string]any{"expiresAt": "2100-01-01T00:00:00Z"}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := updateDrillAPI(t, expirationDetail(storedExpiration))
			api.Respond("GET /v3/api-docs", http.StatusOK, expirationDoc)
			respondKey(t, api, assetsURL, "KAST-04", `{"data":[{"id":"`+idKAST04+`","key":"KAST-04","name":"Domain"}],`+
				`"pagination":{"currentPage":1,"last":true}}`)
			if _, _, err := updateTicket(t, tt.object, tt.flags...); err != nil {
				t.Fatal(err)
			}
			want := map[string]any{"type": "CERTIFICATE", "expiresAt": "2099-03-31T21:59:59Z", "firstReminderDays": float64(90),
				"renewalMonths": float64(12), "assetId": idKAST03}
			for k, v := range tt.want {
				want[k] = v
			}
			got := sentBody(t, api)
			if !reflect.DeepEqual(got["expiration"], want) || got["type"] != "EXPIRATION" {
				t.Errorf("expiration = %v\nwant         %v", got["expiration"], want)
			}
		})
	}
}

func TestUpdateWithTheStoredExpirationValueSendsNothing(t *testing.T) {
	api := updateDrillAPI(t, expirationDetail(storedExpiration))
	api.Respond("GET /v3/api-docs", http.StatusOK, expirationDoc)
	if _, _, err := updateTicket(t, `{"expiration": {"renewalMonths": 12}}`); !errors.Is(err, terminal.ErrNothingToUpdate) {
		t.Fatalf("err = %v", err)
	}
	noWrite(t, api)
}

func TestUpdateWithTheStoredExpiryGivenWithAnOffsetSendsNothing(t *testing.T) {
	api := updateDrillAPI(t, expirationDetail(storedExpiration))
	api.Respond("GET /v3/api-docs", http.StatusOK, expirationDoc)
	_, _, err := updateTicket(t, `{"expiration": {"expiresAt": "2099-03-31T23:59:59+02:00"}}`)
	if !errors.Is(err, terminal.ErrNothingToUpdate) {
		t.Fatalf("err = %v", err)
	}
	noWrite(t, api)
}

func TestUpdateExpirationRefusalsWriteNothing(t *testing.T) {
	tests := []struct {
		name, detail, object string
		flags                []string
		want                 string
	}{
		{"out of EXPIRATION", expirationDetail(storedExpiration), `{"type": "BUG", "expiration": null}`, nil,
			"an EXPIRATION ticket keeps its type, and no other ticket becomes one"},
		{"into EXPIRATION", plainDetail(`,"expiration":null`), `{"type": "EXPIRATION", "expiration": ` + validExpiration + `}`, nil,
			"an EXPIRATION ticket keeps its type, and no other ticket becomes one"},
		{"expiration on a BUG", plainDetail(`,"expiration":null`), `{"expiration": ` + validExpiration + `}`, nil,
			`"expiration" and --asset apply only to "type": "EXPIRATION"`},
		{"asset on a BUG", plainDetail(`,"expiration":null`), `{}`, []string{"--asset", "KAST-03"},
			`ticket OPS-42 is a BUG: "expiration" and --asset apply only to "type": "EXPIRATION"`},
		{"expiration cleared", expirationDetail(storedExpiration), `{"expiration": null}`, nil,
			`an EXPIRATION ticket needs "expiration"`},
		{"out of range", expirationDetail(storedExpiration), `{"expiration": {"renewalMonths": 0}}`, nil,
			`"expiration.renewalMonths" must be 1 to 120`},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := updateDrillAPI(t, tt.detail)
			api.Respond("GET /v3/api-docs", http.StatusOK, expirationDoc)
			_, _, err := updateTicket(t, tt.object, tt.flags...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			// The ticket is read to know its stored type; no asset is looked up and nothing written.
			wantCalls := []string{"GET /kazan/boards", "GET /kazan/tickets", "GET " + ticketURL}
			if calls := api.Calls(); !reflect.DeepEqual(calls, wantCalls) {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

// lapsedAt is the expiry 2020-01-01T00:00:00Z the lapsed fixtures carry, shown in the local zone.
var lapsedAt = time.Date(2020, 1, 1, 0, 0, 0, 0, time.UTC)

func TestGetPrintsTheExpiration(t *testing.T) {
	tests := []struct {
		name, expiration string
		want, absent     []string
	}{
		{"recurring with asset", strings.Replace(storedExpiration, `"previousTicketKey":null`, `"previousTicketKey":"OPS-7"`, 1),
			[]string{"Expiration Type: CERTIFICATE\n", "Expires: 2099-0", "First Reminder: 90 days before\n",
				"Renewal: every 12 months\n", "Asset: KAST-03 Wildcard TLS\n", "Previous Expiration: OPS-7\n"},
			[]string{"(expired)", "Next Expiration"}},
		{"lapsed one-off, asset hidden", `{"type":"DOMAIN","expiresAt":"2020-01-01T00:00:00Z","firstReminderDays":30,` +
			`"renewalMonths":null,"assetId":"` + idKAST03 + `","assetKey":null,"assetName":null,"nextTicketId":"` + idT43 + `"}`,
			[]string{"Expiration Type: DOMAIN\n", "Expires: " + lapsedAt.Local().Format("2006-01-02 15:04 -07:00") + " (expired)\n", "Renewal: one-off\n", "Asset: " + idKAST03 + "\n",
				"Next Expiration: " + idT43 + " (deleted)\n"},
			[]string{"(deleted)\nRenewal", "Asset: " + idKAST03 + " (deleted)"}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newTicketAPI(t)
			api.Respond("GET "+ticketURL, http.StatusOK, expirationDetail(tt.expiration))
			out, _, err := runCLI(t, "", "kazan", "ticket", "get", "OPS-42")
			if err != nil {
				t.Fatal(err)
			}
			for _, want := range tt.want {
				if !strings.Contains(out, want) {
					t.Errorf("out lacks %q:\n%s", want, out)
				}
			}
			for _, absent := range tt.absent {
				if strings.Contains(out, absent) {
					t.Errorf("out has %q:\n%s", absent, out)
				}
			}
		})
	}
}

func TestListOfExpirationsSortsByExpiryAndShowsExpires(t *testing.T) {
	expiring := strings.TrimSuffix(ticketJSON(idT42, "OPS-42", "Renew TLS", idOps, "OPS"), "}") +
		`,"type":"EXPIRATION","expirationType":"CERTIFICATE","expiresAt":"2020-01-01T00:00:00Z"}`
	tests := []struct {
		name      string
		args      []string
		wantQuery string
		expires   bool
	}{
		{"all", []string{"all", "--type", "expiration"}, "sortBy=expiration.expiresAt&sortDirection=ASC&types=EXPIRATION", true},
		{"mine, sort direction given", []string{"mine", "--type", "EXPIRATION", "--sort-dir", "desc"},
			"assigneeIds=u1&sortBy=expiration.expiresAt&sortDirection=DESC&types=EXPIRATION", true},
		{"sort given", []string{"all", "--type", "EXPIRATION", "--sort-by", "dueDate"}, "sortBy=dueDate&types=EXPIRATION", true},
		{"another type too", []string{"all", "--type", "EXPIRATION,BUG"}, "types=EXPIRATION&types=BUG", false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newTicketAPI(t)
			api.Respond("GET /users/me", http.StatusOK, clitest.UserMeJSON)
			var query string
			captureQuery(api, "GET /kazan/tickets", `{"data":[`+expiring+`]}`, &query)
			out, _, err := runCLI(t, "", append([]string{"kazan", "ticket"}, tt.args...)...)
			if err != nil {
				t.Fatal(err)
			}
			if query != tt.wantQuery {
				t.Errorf("query = %s, want %s", query, tt.wantQuery)
			}
			header := strings.SplitN(out, "\n", 2)[0]
			if strings.HasSuffix(header, "EXPIRES") != tt.expires || strings.Contains(out, lapsedAt.Local().Format(time.DateOnly)+" (expired)") != tt.expires {
				t.Errorf("out =\n%s", out)
			}
		})
	}
}

func TestListOfExpirationsOnTheBoardSortsByExpiry(t *testing.T) {
	api := newTicketAPI(t)
	var query string
	captureQuery(api, "GET /kazan/boards/"+idOps+"/tickets", `{"data":[]}`, &query)
	if _, _, err := runCLI(t, "", "kazan", "ticket", "list", "--type", "EXPIRATION"); err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(query, "sortBy=expiration.expiresAt&sortDirection=ASC") {
		t.Errorf("query = %s", query)
	}
}

func TestCreateHelpListsTheExpirationFields(t *testing.T) {
	newExpirationAPI(t)
	out, _, err := runCLI(t, "", "kazan", "ticket", "create", "--help")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{`under "expiration"`, `"firstReminderDays": integer,  (required)`, "--asset",
		`"type": "CERTIFICATE" | "DOMAIN"`, "oba kazan ticket create --asset KAST-03"} {
		if !strings.Contains(out, want) {
			t.Errorf("help lacks %q:\n%s", want, out)
		}
	}
}
