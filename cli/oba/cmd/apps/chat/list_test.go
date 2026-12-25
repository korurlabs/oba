package chat

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestSpaceListPrintsTableWithOrganizationHeader(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/spaces", http.StatusOK, spacesJSON)
	out, _, err := runCLI(t, "", "chat", "space", "list")
	if err != nil {
		t.Fatal(err)
	}
	want := "NAME         MEMBER  MEMBERS  ID\n" +
		"Engineering  yes     4        " + spaceEng + "\n" +
		"Sales        no      2        " + spaceSales + "\n"
	if out != want {
		t.Errorf("out = %q", out)
	}
	if org := api.Request("GET /chat/spaces").Org; org != "11111111-1111-4111-8111-111111111111" {
		t.Errorf("organization header = %q", org)
	}
}

func TestSpaceListJSONIsTheAPIData(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/spaces", http.StatusOK, spacesJSON)
	out, err := runJSON(t, "", "chat", "space", "list")
	if err != nil || !strings.HasPrefix(strings.TrimSpace(out), "[") || !strings.Contains(out, `"name": "Sales"`) {
		t.Errorf("json = %s, err = %v", out, err)
	}
}

func TestChannelListShowsEveryChannelWithItsSpace(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/spaces", http.StatusOK, spacesJSON)
	api.Respond("GET /chat/channels", http.StatusOK, channelsJSON)
	out, _, err := runCLI(t, "", "chat", "channel", "list")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{"#general     -", "#releases    Engineering  TEXT  Ship it", "#ops-team-2  Sales"} {
		if !strings.Contains(out, want) {
			t.Errorf("out lacks %q:\n%s", want, out)
		}
	}
	wantCalls(t, api, "GET /chat/spaces", "GET /chat/channels")
}

func TestChannelListSpaceFilterKeepsItsChannelsAlsoInJSON(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/spaces", http.StatusOK, spacesJSON)
	api.Respond("GET /chat/channels", http.StatusOK, channelsJSON)
	out, err := runJSON(t, "", "chat", "channel", "list", "--space", "engineering")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, chanReleases) || !strings.Contains(out, chanOps1) ||
		strings.Contains(out, chanGeneral) || strings.Contains(out, chanOps2) {
		t.Errorf("json = %s", out)
	}
	if strings.Contains(out, `"memberCount": 4`) {
		t.Errorf("json holds the spaces lookup: %s", out)
	}
}

func TestChannelListUnknownSpaceIsNotFoundWithCandidates(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/spaces", http.StatusOK, spacesJSON)
	_, _, err := runCLI(t, "", "chat", "channel", "list", "--space", "Eng")
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), `space "Eng" not found`) ||
		!strings.Contains(err.Error(), "Available spaces: Engineering, Sales") {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api, "GET /chat/spaces")
}

func TestChannelListEmptySpaceIsRefusedBeforeAnyCall(t *testing.T) {
	api := newChatAPI(t)
	_, _, err := runCLI(t, "", "chat", "channel", "list", "--space", " ")
	if err == nil || !strings.Contains(err.Error(), "--space needs a space name or id") {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api)
}

func TestChannelListShowsTheIDOfASpaceTheCallerDoesNotSee(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/spaces", http.StatusOK, `{"data":[]}`)
	api.Respond("GET /chat/channels", http.StatusOK, channelsJSON)
	out, _, err := runCLI(t, "", "chat", "channel", "list")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "#releases    "+spaceEng) {
		t.Errorf("out = %s", out)
	}
}

func TestChannelListFindsTheSpaceByEachStepOfTheOrder(t *testing.T) {
	const spaces = `{"data":[` +
		`{"id":"` + spaceEng + `","name":"Sales"},` +
		`{"id":"` + spaceSales + `","name":"sales"}]}`
	for name, tc := range map[string]struct{ arg, spaces, channelID string }{
		"id":                     {spaceSales, spaces, chanOps2},
		"exact name":             {"sales", spaces, chanOps2},
		"name with case ignored": {"SALES", spacesJSON, chanOps2},
	} {
		t.Run(name, func(t *testing.T) {
			api := newChatAPI(t)
			api.Respond("GET /chat/spaces", http.StatusOK, tc.spaces)
			api.Respond("GET /chat/channels", http.StatusOK, channelsJSON)
			out, _, err := runCLI(t, "", "chat", "channel", "list", "--space", tc.arg)
			if err != nil {
				t.Fatal(err)
			}
			if !strings.Contains(out, tc.channelID) || strings.Contains(out, chanReleases) {
				t.Errorf("out = %s", out)
			}
			wantCalls(t, api, "GET /chat/spaces", "GET /chat/channels")
		})
	}
}

func TestChannelListAmbiguousSpaceIsRefusedWithIDs(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/spaces", http.StatusOK, `{"data":[{"id":"`+spaceEng+`","name":"Sales"},{"id":"`+spaceSales+`","name":"sales"}]}`)
	_, _, err := runCLI(t, "", "chat", "channel", "list", "--space", "SALES")
	if err == nil || !strings.Contains(err.Error(), spaceEng+"  Sales") || !strings.Contains(err.Error(), spaceSales+"  sales") {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api, "GET /chat/spaces")
}
