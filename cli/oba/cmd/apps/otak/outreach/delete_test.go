package outreach

import (
	"encoding/json"
	"errors"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

const (
	deleteOne = "11111111-1111-4111-8111-111111111111"
	deleteTwo = "22222222-2222-4222-8222-222222222222"
)

func deletePath(id string) string { return outreachesPath + "/" + id }

func deleteRoute(id string) string { return "DELETE " + deletePath(id) }

func deleteTargetJSON(id, title, status, sentTo string) string {
	return `{"data":{"id":"` + id + `","title":"` + title + `","type":"MAIL","status":"` + status +
		`","contact":{"id":"` + contactID + `","name":"Jan de Vries"},"sentTo":` + sentTo + `}}`
}

// newDeleteAPI starts a signed-in mock API with a SENT and a DRAFT outreach whose deletes succeed.
func newDeleteAPI(t *testing.T, isTerminal bool) *clitest.MockAPI {
	t.Helper()
	api := clitest.NewSignedInAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, isTerminal)
	api.Respond("GET "+deletePath(deleteOne), http.StatusOK, deleteTargetJSON(deleteOne, "Test mail", "SENT", `"ayse@korur.com"`))
	api.Respond("GET "+deletePath(deleteTwo), http.StatusOK, deleteTargetJSON(deleteTwo, "Draft", "DRAFT", "null"))
	api.Respond(deleteRoute(deleteOne), http.StatusOK, `{"message":"Outreach deleted successfully"}`)
	api.Respond(deleteRoute(deleteTwo), http.StatusOK, `{"message":"Outreach deleted successfully"}`)
	return api
}

func runDelete(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLILines(t, newRoot(), stdin, append([]string{"otak", "outreach", "delete"}, args...)...)
}

const (
	deletedOneLine = "Deleted outreach " + deleteOne + " (Test mail, SENT, Jan de Vries, to ayse@korur.com)\n"
	deletedTwoLine = "Deleted outreach " + deleteTwo + " (Draft, DRAFT, Jan de Vries, to -)\n"
)

func deletes(api *clitest.MockAPI) []string {
	var calls []string
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "DELETE ") {
			calls = append(calls, call)
		}
	}
	return calls
}

func TestOutreachDeleteWithYes(t *testing.T) {
	api := newDeleteAPI(t, false)
	out, _, err := runDelete(t, "", deleteOne, " "+deleteTwo+" ", "--yes")
	if err != nil {
		t.Fatal(err)
	}
	if want := deletedOneLine + deletedTwoLine; out != want {
		t.Errorf("out = %q, want %q", out, want)
	}
	want := []string{"GET " + deletePath(deleteOne), "GET " + deletePath(deleteTwo), deleteRoute(deleteOne), deleteRoute(deleteTwo)}
	if calls := api.Calls(); strings.Join(calls, ",") != strings.Join(want, ",") {
		t.Errorf("calls = %v", calls)
	}
}

func TestOutreachDeleteAsksOnceNamingEach(t *testing.T) {
	api := newDeleteAPI(t, true)
	out, _, err := runDelete(t, "y\n", deleteOne, deleteTwo)
	if err != nil {
		t.Fatal(err)
	}
	question := "Delete 2 outreach(es) for good, with their test sends, mail and attachments?\n" +
		"  " + deleteOne + " (Test mail, SENT, Jan de Vries, to ayse@korur.com)\n" +
		"  " + deleteTwo + " (Draft, DRAFT, Jan de Vries, to -) (y/n) "
	if strings.Count(out, "(y/n)") != 1 || !strings.HasPrefix(out, question) {
		t.Errorf("out = %q", out)
	}
	if len(deletes(api)) != 2 {
		t.Errorf("calls = %v", api.Calls())
	}
}

func TestOutreachDeleteCancelled(t *testing.T) {
	api := newDeleteAPI(t, true)
	buf := startJSON(t)
	out, _, err := runDelete(t, "n\n", deleteOne)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasSuffix(out, "Cancelled.\n") || len(deletes(api)) != 0 {
		t.Errorf("out = %q, calls = %v", out, api.Calls())
	}
	if got := flushedJSON(t, buf); got != "null" {
		t.Errorf("result = %q, want null", got)
	}
}

func TestOutreachDeleteWithoutTerminalNeedsYes(t *testing.T) {
	api := newDeleteAPI(t, false)
	_, _, err := runDelete(t, "", deleteOne)
	if !errors.Is(err, terminal.ErrDeleteNeedsYes) {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestOutreachDeleteRefusedBeforeAnyCall(t *testing.T) {
	tests := []struct {
		name string
		args []string
		want string
	}{
		{"no id", []string{"--yes"}, "requires at least 1 arg"},
		{"empty id", []string{" ", "--yes"}, "an outreach id is empty"},
		{"twice", []string{deleteOne, " " + deleteOne, "--yes"}, "is given twice"},
		{"twice in another case", []string{"abc-def", "ABC-def", "--yes"}, "is given twice"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newDeleteAPI(t, false)
			_, _, err := runDelete(t, "", tt.args...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestOutreachDeleteUnknownIDExits2BeforeAnyDelete(t *testing.T) {
	api := newDeleteAPI(t, false)
	api.Respond("GET "+deletePath(deleteTwo), http.StatusNotFound, `{"error":{"code":"OTK_NOT_005","message":"outreach not found"}}`)
	_, _, err := runDelete(t, "", deleteOne, deleteTwo, "--yes")
	if client.ExitCode(err) != 2 || len(deletes(api)) != 0 {
		t.Fatalf("err = %v, exit %d, calls = %v", err, client.ExitCode(err), api.Calls())
	}
	if want := "outreach " + deleteTwo + " not found in this organization"; err.Error() != want {
		t.Errorf("err = %q, want %q", err, want)
	}
}

// A member is refused by the API: the run stops at the first outreach with exit 3 and the second
// is never tried.
func TestOutreachDeleteStopsAtFirstError(t *testing.T) {
	api := newDeleteAPI(t, false)
	api.Respond(deleteRoute(deleteOne), http.StatusForbidden, `{"error":{"code":"ORG_SEC_003","message":"Insufficient role"}}`)
	out, _, err := runDelete(t, "", deleteOne, deleteTwo, "--yes")
	if err == nil || err.Error() != "stopped at outreach "+deleteOne+" after 0 of 2 deleted: ORG_SEC_003: Insufficient role" {
		t.Fatalf("err = %v", err)
	}
	if client.ExitCode(err) != 3 || out != "" {
		t.Errorf("exit %d, out = %q", client.ExitCode(err), out)
	}
	if calls := deletes(api); len(calls) != 1 {
		t.Errorf("deletes = %v", calls)
	}
}

func TestOutreachDeleteJSONKeepsDeletedOnFailure(t *testing.T) {
	api := newDeleteAPI(t, false)
	api.Respond(deleteRoute(deleteTwo), http.StatusNotFound, `{"error":{"code":"OTK_NOT_005","message":"outreach not found"}}`)
	buf := startJSON(t)
	out, _, err := runDelete(t, "", deleteOne, deleteTwo, "--yes")
	if client.ExitCode(err) != 2 || out != deletedOneLine {
		t.Fatalf("err = %v, exit %d, out = %q", err, client.ExitCode(err), out)
	}
	if !strings.Contains(err.Error(), "after 1 of 2 deleted") {
		t.Errorf("err = %v", err)
	}
	var got []client.Outreach
	if err := json.Unmarshal([]byte(flushedJSON(t, buf)), &got); err != nil {
		t.Fatal(err)
	}
	if len(got) != 1 || got[0].ID != deleteOne || len(deletes(api)) != 2 {
		t.Errorf("result = %+v, calls = %v", got, api.Calls())
	}
}

func TestOutreachDeleteJSONIsTheDeletedOutreaches(t *testing.T) {
	newDeleteAPI(t, false)
	buf := startJSON(t)
	if _, _, err := runDelete(t, "", deleteOne, deleteTwo, "--yes"); err != nil {
		t.Fatal(err)
	}
	var got []client.Outreach
	if err := json.Unmarshal([]byte(flushedJSON(t, buf)), &got); err != nil {
		t.Fatal(err)
	}
	if len(got) != 2 || got[0].Status != "SENT" || got[1].ID != deleteTwo {
		t.Errorf("result = %+v", got)
	}
}
