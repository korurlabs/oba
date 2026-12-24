package chat

import (
	"encoding/json"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

// rootMessageJSON is msgRoot in channel; with a thread when withThread is set.
func rootMessageJSON(channel string, withThread bool) string {
	thread := "null"
	if withThread {
		thread = `{"threadId":"` + threadID + `","messageCount":3}`
	}
	return `{"data":{"id":"` + msgRoot + `","channelId":"` + channel + `","threadId":null,"content":"x","thread":` + thread + `}}`
}

func TestReadBySlugPrintsMessagesOldestFirstWithNames(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/channels", http.StatusOK, channelsJSON)
	api.Handle("GET /chat/messages", func(w http.ResponseWriter, r *http.Request) {
		if q := r.URL.Query(); q.Get("channelId") != chanGeneral || q.Get("limit") != "20" {
			t.Errorf("query = %s", r.URL.RawQuery)
		}
		clitest.WriteJSON(w, pageJSON)
	})
	out, _, err := runCLI(t, "", "chat", "read", "#general")
	if err != nil {
		t.Fatal(err)
	}
	ada := strings.Index(out, "Ada Lovelace  "+msgRoot)
	bob := strings.Index(out, "Bob Stone  "+msgReply)
	if ada < 0 || bob < ada {
		t.Errorf("out = %s", out)
	}
	for _, want := range []string{"  Release is out, thanks @Bob Stone!\n", "--thread " + msgRoot, "  Great\n", "[1 files]"} {
		if !strings.Contains(out, want) {
			t.Errorf("out lacks %q:\n%s", want, out)
		}
	}
	wantCalls(t, api, "GET /chat/channels", "GET /chat/messages")
}

func TestReadJSONIsTheMessagePage(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/channels", http.StatusOK, channelsJSON)
	api.Respond("GET /chat/messages", http.StatusOK, pageJSON)
	out, err := runJSON(t, "", "chat", "read", "General", "--limit", "5")
	if err != nil {
		t.Fatal(err)
	}
	var page struct {
		Items []json.RawMessage `json:"items"`
	}
	if json.Unmarshal([]byte(out), &page) != nil || len(page.Items) != 2 || strings.Contains(out, chanOps2) {
		t.Errorf("json = %s", out)
	}
}

func TestReadAmbiguousNameIsRefusedWithIDs(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/channels", http.StatusOK, channelsJSON)
	_, _, err := runCLI(t, "", "chat", "read", "Ops")
	if err == nil || !strings.Contains(err.Error(), `2 channels match "Ops"`) ||
		!strings.Contains(err.Error(), chanOps1+"  #ops-team") || !strings.Contains(err.Error(), chanOps2+"  #ops-team-2") {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api, "GET /chat/channels")
}

func TestReadPartialNameIsNotFound(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/channels", http.StatusOK, channelsJSON)
	_, _, err := runCLI(t, "", "chat", "read", "gen")
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), `channel "gen" not found in this organization`) ||
		!strings.Contains(err.Error(), "#general, #releases") {
		t.Fatalf("err = %v", err)
	}
}

func TestReadLimitOutOfRangeMakesNoCall(t *testing.T) {
	api := newChatAPI(t)
	_, _, err := runCLI(t, "", "chat", "read", "general", "--limit", "51")
	if err == nil || !strings.Contains(err.Error(), "--limit must be 1 to 50") {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api)
}

func TestReadThreadReadsTheThreadOfTheMessage(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages/"+msgRoot, http.StatusOK, rootMessageJSON(chanGeneral, true))
	api.Respond("GET /chat/threads/"+threadID+"/messages?limit=20", http.StatusOK, pageJSON)
	out, err := runJSON(t, "", "chat", "read", chanGeneral, "--thread", msgRoot)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, `"items"`) || strings.Contains(out, `"content": "x"`) {
		t.Errorf("json = %s", out)
	}
	wantCalls(t, api, "GET /chat/messages/"+msgRoot, "GET /chat/threads/"+threadID+"/messages")
}

func TestReadThreadOfAMessageInAnotherChannelIsRefused(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages/"+msgRoot, http.StatusOK, rootMessageJSON(chanReleases, true))
	_, _, err := runCLI(t, "", "chat", "read", chanGeneral, "--thread", msgRoot)
	if err == nil || !strings.Contains(err.Error(), "is not in channel "+chanGeneral) {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api, "GET /chat/messages/"+msgRoot)
}

func TestReadThreadOfAMessageWithoutThreadIsRefused(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages/"+msgRoot, http.StatusOK, rootMessageJSON(chanGeneral, false))
	_, _, err := runCLI(t, "", "chat", "read", chanGeneral, "--thread", msgRoot)
	if err == nil || !strings.Contains(err.Error(), "has no thread") {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api, "GET /chat/messages/"+msgRoot)
}
