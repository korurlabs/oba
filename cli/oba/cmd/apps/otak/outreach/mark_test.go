package outreach

import (
	"bytes"
	"encoding/json"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const secondOutreachID = "88888888-8888-4888-8888-888888888888"

func purposePath(id string) string { return outreachesPath + "/" + id + "/purpose" }

func markedJSON(id, purpose string) string {
	return strings.Replace(outreachJSON("SENT", `,"purpose":"`+purpose+`"`), outreachID, id, 1)
}

func TestOutreachMarkTest(t *testing.T) {
	api := clitest.NewSignedInAPI(t)
	api.Respond("PUT "+purposePath(outreachID), http.StatusOK, `{"data":`+markedJSON(outreachID, "TEST")+`}`)

	out, _, err := runCLI(t, "otak", "outreach", "mark", outreachID, "--test")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Marked outreach "+outreachID+" (First contact) as TEST\n" {
		t.Errorf("out = %q", out)
	}
	if body := api.Request("PUT " + purposePath(outreachID)).Body; body != `{"purpose":"TEST"}` {
		t.Errorf("body = %q", body)
	}
}

func TestOutreachMarkReal(t *testing.T) {
	api := clitest.NewSignedInAPI(t)
	api.Respond("PUT "+purposePath(outreachID), http.StatusOK, `{"data":`+markedJSON(outreachID, "REAL")+`}`)

	out, _, err := runCLI(t, "otak", "outreach", "mark", outreachID, "--real")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "as REAL") {
		t.Errorf("out = %q", out)
	}
	if body := api.Request("PUT " + purposePath(outreachID)).Body; body != `{"purpose":"REAL"}` {
		t.Errorf("body = %q", body)
	}
}

func TestOutreachMarkFlagRules(t *testing.T) {
	cases := map[string][]string{
		"neither flag": {"otak", "outreach", "mark", outreachID},
		"both flags":   {"otak", "outreach", "mark", outreachID, "--test", "--real"},
		"no id":        {"otak", "outreach", "mark", "--test"},
		"blank id":     {"otak", "outreach", "mark", " ", "--test"},
	}
	for name, args := range cases {
		t.Run(name, func(t *testing.T) {
			api := clitest.NewSignedInAPI(t)
			_, _, err := runCLI(t, args...)
			if err == nil {
				t.Fatal("want an error")
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestOutreachMarkMultipleInOrder(t *testing.T) {
	api := clitest.NewSignedInAPI(t)
	api.Respond("PUT "+purposePath(outreachID), http.StatusOK, `{"data":`+markedJSON(outreachID, "TEST")+`}`)
	api.Respond("PUT "+purposePath(secondOutreachID), http.StatusOK, `{"data":`+markedJSON(secondOutreachID, "TEST")+`}`)

	out, _, err := runCLI(t, "otak", "outreach", "mark", outreachID, secondOutreachID, "--test")
	if err != nil {
		t.Fatal(err)
	}
	lines := strings.Split(strings.TrimSpace(out), "\n")
	if len(lines) != 2 || !strings.Contains(lines[0], outreachID) || !strings.Contains(lines[1], secondOutreachID) {
		t.Errorf("out = %q", out)
	}
	calls := api.Calls()
	if len(calls) != 2 || calls[0] != "PUT "+purposePath(outreachID) || calls[1] != "PUT "+purposePath(secondOutreachID) {
		t.Errorf("calls = %v", calls)
	}
}

func TestOutreachMarkStopsAtFirstError(t *testing.T) {
	api := clitest.NewSignedInAPI(t)
	api.Respond("PUT "+purposePath(outreachID), http.StatusForbidden,
		`{"error":{"code":"OTK_AUT_001","message":"Admin role required."}}`)
	api.Respond("PUT "+purposePath(secondOutreachID), http.StatusOK, `{"data":`+markedJSON(secondOutreachID, "TEST")+`}`)

	out, _, err := runCLI(t, "otak", "outreach", "mark", outreachID, secondOutreachID, "--test")
	if err == nil || !strings.Contains(err.Error(), "failed to mark outreach "+outreachID) ||
		!strings.Contains(err.Error(), "OTK_AUT_001") {
		t.Fatalf("err = %v", err)
	}
	if out != "" {
		t.Errorf("out = %q", out)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestOutreachMarkErrorAfterSuccessKeepsEarlierLine(t *testing.T) {
	api := clitest.NewSignedInAPI(t)
	api.Respond("PUT "+purposePath(outreachID), http.StatusOK, `{"data":`+markedJSON(outreachID, "TEST")+`}`)
	api.Respond("PUT "+purposePath(secondOutreachID), http.StatusNotFound,
		`{"error":{"code":"OTK_NF_001","message":"Outreach not found."}}`)

	out, _, err := runCLI(t, "otak", "outreach", "mark", outreachID, secondOutreachID, "--test")
	if err == nil || !strings.Contains(err.Error(), "failed to mark outreach "+secondOutreachID) {
		t.Fatalf("err = %v", err)
	}
	if !strings.Contains(out, "Marked outreach "+outreachID) {
		t.Errorf("out = %q", out)
	}
}

// The oba root turns --json on through jsonout; this tree has no root, so the tests do the same.
func TestOutreachMarkJSONIsArray(t *testing.T) {
	api := clitest.NewSignedInAPI(t)
	api.Respond("PUT "+purposePath(outreachID), http.StatusOK, `{"data":`+markedJSON(outreachID, "TEST")+`}`)
	api.Respond("PUT "+purposePath(secondOutreachID), http.StatusOK, `{"data":`+markedJSON(secondOutreachID, "TEST")+`}`)
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)

	if _, _, err := runCLI(t, "otak", "outreach", "mark", outreachID, secondOutreachID, "--test"); err != nil {
		t.Fatal(err)
	}
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	var got []map[string]any
	if err := json.Unmarshal(buf.Bytes(), &got); err != nil {
		t.Fatalf("out %q: %v", buf.String(), err)
	}
	if len(got) != 2 || got[0]["id"] != outreachID || got[1]["id"] != secondOutreachID || got[1]["purpose"] != "TEST" {
		t.Errorf("got = %v", got)
	}
}

func TestOutreachMarkJSONKeepsMarkedOnesWhenALaterOneFails(t *testing.T) {
	api := clitest.NewSignedInAPI(t)
	api.Respond("PUT "+purposePath(outreachID), http.StatusOK, `{"data":`+markedJSON(outreachID, "TEST")+`}`)
	api.Respond("PUT "+purposePath(secondOutreachID), http.StatusNotFound,
		`{"error":{"code":"OTK_NF_001","message":"Outreach not found."}}`)
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)

	if _, _, err := runCLI(t, "otak", "outreach", "mark", outreachID, secondOutreachID, "--test"); err == nil {
		t.Fatal("want an error")
	}
	if !jsonout.KeptOnFailure() {
		t.Fatal("the output is not kept on failure")
	}
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	var got []map[string]any
	if err := json.Unmarshal(buf.Bytes(), &got); err != nil || len(got) != 1 || got[0]["id"] != outreachID {
		t.Errorf("out %q, err %v", buf.String(), err)
	}
}
