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

func TestSendArgumentTextPostsToTheChannel(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/channels", http.StatusOK, channelsJSON)
	var got sentRequest
	handleSend(t, api, &got)
	out, _, err := runCLI(t, "", "chat", "send", "releases", "Release is out")
	if err != nil {
		t.Fatal(err)
	}
	if got.Content != "Release is out" || got.ChannelID != chanReleases || got.ThreadID != "" || got.ClientNonce == "" {
		t.Errorf("sent = %+v", got)
	}
	if out != "Sent message "+sentMsgID+" to channel "+chanReleases+"\n" {
		t.Errorf("out = %q", out)
	}
	wantCalls(t, api, "GET /chat/channels", "POST /chat/messages")
}

func TestSendStdinTextAndJSONIsTheSentMessage(t *testing.T) {
	api := newChatAPI(t)
	var got sentRequest
	handleSend(t, api, &got)
	out, err := runJSON(t, "Line one\nLine two\n", "chat", "send", chanGeneral)
	if err != nil {
		t.Fatal(err)
	}
	if got.Content != "Line one\nLine two" || got.ChannelID != chanGeneral {
		t.Errorf("sent = %+v", got)
	}
	if !strings.Contains(out, `"id": "`+sentMsgID+`"`) {
		t.Errorf("json = %s", out)
	}
	wantCalls(t, api, "POST /chat/messages")
}

func TestSendWithoutTextOnATerminalMakesNoCall(t *testing.T) {
	api := newChatAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	_, _, err := runCLI(t, "", "chat", "send", "general")
	if err == nil || !strings.Contains(err.Error(), "no text") {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api)
}

func TestSendEmptyStdinMakesNoCall(t *testing.T) {
	api := newChatAPI(t)
	_, _, err := runCLI(t, "  \n", "chat", "send", "general")
	if err == nil || !strings.Contains(err.Error(), "the message is empty") {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api)
}

func TestSendThreadStartsTheThreadWhenThereIsNone(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages/"+msgRoot, http.StatusOK, rootMessageJSON(chanGeneral, false))
	api.Handle("POST /chat/threads", func(w http.ResponseWriter, r *http.Request) {
		body, _ := json.Marshal(map[string]string{"rootMessageId": msgRoot})
		if req := api.Request("POST /chat/threads"); req.Body != string(body) {
			t.Errorf("thread body = %s", req.Body)
		}
		clitest.WriteJSON(w, `{"data":{"id":"`+threadID+`","rootMessageId":"`+msgRoot+`"}}`)
	})
	var got sentRequest
	handleSend(t, api, &got)
	out, err := runJSON(t, "", "chat", "send", chanGeneral, "On it", "--thread", msgRoot)
	if err != nil {
		t.Fatal(err)
	}
	if got.ThreadID != threadID || got.ChannelID != chanGeneral {
		t.Errorf("sent = %+v", got)
	}
	if !strings.Contains(out, sentMsgID) || strings.Contains(out, `"rootMessageId"`) {
		t.Errorf("json = %s", out)
	}
	wantCalls(t, api, "GET /chat/messages/"+msgRoot, "POST /chat/threads", "POST /chat/messages")
}

func TestSendThreadRepliesInTheExistingThread(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages/"+msgRoot, http.StatusOK, rootMessageJSON(chanGeneral, true))
	var got sentRequest
	handleSend(t, api, &got)
	if _, _, err := runCLI(t, "", "chat", "send", chanGeneral, "On it", "--thread", msgRoot); err != nil {
		t.Fatal(err)
	}
	if got.ThreadID != threadID {
		t.Errorf("sent = %+v", got)
	}
	wantCalls(t, api, "GET /chat/messages/"+msgRoot, "POST /chat/messages")
}

func TestSendAmbiguousChannelSendsNothing(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/channels", http.StatusOK, channelsJSON)
	_, _, err := runCLI(t, "", "chat", "send", "ops", "hi")
	if err == nil || !strings.Contains(err.Error(), "pass the id instead") {
		t.Fatalf("err = %v", err)
	}
	// No POST route is registered: a send would already have failed the test.
	wantCalls(t, api, "GET /chat/channels")
}

func TestDMByEmailOpensTheConversationAndSends(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/members", http.StatusOK, membersJSON)
	api.Respond("POST /chat/direct", http.StatusOK, `{"data":{"id":"`+directID+`","kind":"ONE_TO_ONE","memberIds":[]}}`)
	var got sentRequest
	handleSend(t, api, &got)
	out, err := runJSON(t, "", "chat", "dm", "ADA@example.com", "Can you review?")
	if err != nil {
		t.Fatal(err)
	}
	if body := api.Request("POST /chat/direct").Body; body != `{"userId":"`+userAda+`"}` {
		t.Errorf("direct body = %s", body)
	}
	if got.ChannelID != directID || got.Content != "Can you review?" {
		t.Errorf("sent = %+v", got)
	}
	if !strings.Contains(out, sentMsgID) || strings.Contains(out, "ONE_TO_ONE") {
		t.Errorf("json = %s", out)
	}
	wantCalls(t, api, "GET /chat/members", "POST /chat/direct", "POST /chat/messages")
}

func TestDMByNameWithCaseIgnored(t *testing.T) {
	api := newChatAPI(t)
	api.Handle("GET /chat/members", func(w http.ResponseWriter, r *http.Request) {
		if r.URL.RawQuery != "" {
			t.Errorf("member lookup query = %s, want none (search matches partially)", r.URL.RawQuery)
		}
		clitest.WriteJSON(w, membersJSON)
	})
	api.Respond("POST /chat/direct", http.StatusOK, `{"data":{"id":"`+directID+`"}}`)
	var got sentRequest
	handleSend(t, api, &got)
	if _, _, err := runCLI(t, "hello\n", "chat", "dm", "ada lovelace"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("POST /chat/direct").Body; body != `{"userId":"`+userAda+`"}` || got.Content != "hello" {
		t.Errorf("direct body = %s, sent = %+v", body, got)
	}
}

func TestDMAmbiguousNameSendsNothing(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/members", http.StatusOK, membersJSON)
	_, _, err := runCLI(t, "", "chat", "dm", "Bob Stone", "hi")
	if err == nil || !strings.Contains(err.Error(), `2 members match "Bob Stone"`) ||
		!strings.Contains(err.Error(), userBob1+"  Bob Stone <bob@example.com>") || !strings.Contains(err.Error(), userBob2) {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api, "GET /chat/members")
}

func TestDMUnknownMemberIsNotFound(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/members", http.StatusOK, membersJSON)
	_, _, err := runCLI(t, "", "chat", "dm", "Ada", "hi")
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), `member "Ada" not found in this organization`) ||
		strings.Contains(err.Error(), "bob@example.com") {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api, "GET /chat/members")
}
