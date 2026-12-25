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

func TestReadFindsTheChannelByEachStepOfTheOrder(t *testing.T) {
	const channels = `{"data":[` +
		`{"id":"` + chanGeneral + `","name":"Town Hall","slug":"general","type":"TEXT"},` +
		`{"id":"` + chanReleases + `","name":"town hall","slug":"releases","type":"TEXT"},` +
		`{"id":"` + chanOps1 + `","name":"Release Notes","slug":"ops-team","type":"TEXT"}]}`
	for name, tc := range map[string]struct{ arg, channelID string }{
		"id":                     {chanOps2, chanOps2},
		"slug with case ignored": {"#GENERAL", chanGeneral},
		"exact name":             {"town hall", chanReleases},
		"name with case ignored": {"release NOTES", chanOps1},
	} {
		t.Run(name, func(t *testing.T) {
			api := newChatAPI(t)
			api.Respond("GET /chat/channels", http.StatusOK, channels)
			api.Handle("GET /chat/messages", func(w http.ResponseWriter, r *http.Request) {
				if got := r.URL.Query().Get("channelId"); got != tc.channelID {
					t.Errorf("channelId = %s, want %s", got, tc.channelID)
				}
				clitest.WriteJSON(w, pageJSON)
			})
			if _, _, err := runCLI(t, "", "chat", "read", tc.arg); err != nil {
				t.Fatal(err)
			}
			if tc.arg == tc.channelID {
				wantCalls(t, api, "GET /chat/messages")
				return
			}
			wantCalls(t, api, "GET /chat/channels", "GET /chat/messages")
		})
	}
}

func TestReadWithoutAChannelMakesNoCall(t *testing.T) {
	for _, arg := range []string{"", " ", "#"} {
		api := newChatAPI(t)
		_, _, err := runCLI(t, "", "chat", "read", arg)
		if err == nil || !strings.Contains(err.Error(), "a channel name or id is required") {
			t.Errorf("read %q: err = %v", arg, err)
		}
		wantCalls(t, api)
	}
}

func TestReadSaysWhatAMessageWithoutTextIs(t *testing.T) {
	system := func(event, users, content string) string {
		return `"content":"` + content + `","systemEvent":"` + event + `","systemUserIds":[` + users + `]`
	}
	bob := `"` + userBob1 + `"`
	for name, tc := range map[string]struct{ fields, want string }{
		"daily update":             {`"content":"","dailyUpdateId":"u-1","dailyUpdate":{"summaryText":"1. OPS-12\n2. None"}`, "  1. OPS-12\n  2. None\n"},
		"daily update not visible": {`"content":"","dailyUpdateId":"u-1","dailyUpdate":null`, "  [daily update, not visible to you]\n"},
		"pull request":             {`"content":"","pullRequestShareId":"p-1","pullRequestShare":{"summaryText":"Sidebar\nStatus: In Review"}`, "  Sidebar\n  Status: In Review\n"},
		"deleted pull request":     {`"content":"","pullRequestShareId":"p-1","pullRequestShare":null`, "  [pull request share, deleted]\n"},
		"group created":            {system("GROUP_CREATED", bob, ""), "  [created the group with Bob Stone]\n"},
		"members added":            {system("MEMBERS_ADDED", bob+`,"`+userGone+`"`, ""), "  [added Bob Stone, unknown member]\n"},
		"member removed":           {system("MEMBER_REMOVED", bob, ""), "  [removed Bob Stone]\n"},
		"member left":              {system("MEMBER_LEFT", `"`+userAda+`"`, ""), "  [left the group]\n"},
		"group renamed":            {system("GROUP_RENAMED", "", "Launch"), "  [renamed the group to Launch]\n"},
		"group name removed":       {system("GROUP_RENAMED", "", ""), "  [removed the group's name]\n"},
		"owner changed":            {system("OWNER_CHANGED", bob, ""), "  [left the group to Bob Stone, its new owner]\n"},
		"unknown event":            {system("GROUP_ARCHIVED", "", ""), "  [GROUP_ARCHIVED]\n"},
		"unknown kind":             {`"content":""`, "  [no text; --json shows the whole message]\n"},
		"files only":               {`"content":"","attachments":[{}]`, "  [1 files]\n"},
	} {
		t.Run(name, func(t *testing.T) {
			api := newChatAPI(t)
			api.Respond("GET /chat/messages", http.StatusOK, `{"data":{"items":[{"id":"`+msgRoot+`","author":{"userId":"`+userAda+
				`","firstName":"Ada","lastName":"Lovelace"},"createdAt":"2026-12-24T08:15:00Z","users":{`+bob+
				`:{"userId":`+bob+`,"firstName":"Bob","lastName":"Stone"},"`+userGone+
				`":{"userId":"`+userGone+`","firstName":null,"lastName":null,"email":null}},`+tc.fields+`}],"hasOlder":false}}`)
			out, _, err := runCLI(t, "", "chat", "read", chanGeneral)
			if err != nil {
				t.Fatal(err)
			}
			if _, body, _ := strings.Cut(out, "Ada Lovelace  "+msgRoot+"\n"); body != tc.want {
				t.Errorf("body = %q, want %q", body, tc.want)
			}
		})
	}
}

func TestReadShowsMentionsAsAReaderSeesThem(t *testing.T) {
	const ticket, unknown = "bbbbbbbb-0000-4000-8000-000000000001", "bbbbbbbb-0000-4000-8000-000000000002"
	for name, tc := range map[string]struct{ content, want string }{
		"member":                    {"ask <@" + userBob1 + ">", "ask @Bob Stone"},
		"member, id in upper case":  {"ask <@" + strings.ToUpper(userBob1) + ">", "ask @Bob Stone"},
		"member with e-mail only":   {"ask <@" + userAda + ">", "ask @ada@example.com"},
		"member whose account went": {"ask <@" + userGone + ">", "ask @unknown member"},
		"member who left":           {"ask <@" + userBob2 + ">", "ask @unknown member"},
		"person not in users":       {"ask <@" + msgReply + ">", "ask @unknown member"},
		"everyone and here":         {"<@everyone> <@here>!", "@everyone @here!"},
		"ticket":                    {"see <#ticket:" + ticket + ">.", "see ACME-218 Mobile menu."},
		"ticket, older form":        {"see <#" + strings.ToUpper(ticket) + ">.", "see ACME-218 Mobile menu."},
		"ticket without a snapshot": {"see <#ticket:" + unknown + "> <#" + unknown + ">", "see #unknown ticket #unknown ticket"},
		"another type":              {"see <#page:" + ticket + ">", "see <#page:" + ticket + ">"},
		"inline code":               {"type `<@everyone>`, <@here>", "type `<@everyone>`, @here"},
		"code block":                {"```\n<#" + ticket + ">\n```\n<@here>", "```\n  <#" + ticket + ">\n  ```\n  @here"},
	} {
		t.Run(name, func(t *testing.T) {
			content, err := json.Marshal(tc.content)
			if err != nil {
				t.Fatal(err)
			}
			api := newChatAPI(t)
			api.Respond("GET /chat/messages", http.StatusOK, `{"data":{"items":[{"id":"`+msgRoot+`","author":{"userId":"`+userGone+
				`","firstName":null,"lastName":null,"email":null},"createdAt":"2026-12-24T08:15:00Z","content":`+string(content)+`,"users":{`+
				`"`+userBob1+`":{"firstName":"Bob","lastName":"Stone","member":true},"`+userAda+`":{"firstName":null,"lastName":null,"email":"ada@example.com","member":true},`+
				`"`+userBob2+`":{"firstName":"Bea","lastName":"Moss","email":"bea@example.com","member":false},`+
				`"`+userGone+`":{"firstName":null,"lastName":null,"email":null,"member":false}},`+
				`"ticketRefs":[{"ticketId":null,"ticketKey":"ACME-1","ticketTitle":"Removed"},`+
				`{"ticketId":"`+ticket+`","ticketKey":"ACME-218","ticketTitle":"Mobile menu"}]}],"hasOlder":false}}`)
			out, _, err := runCLI(t, "", "chat", "read", chanGeneral)
			if err != nil {
				t.Fatal(err)
			}
			if _, body, _ := strings.Cut(out, "unknown member  "+msgRoot+"\n"); body != "  "+tc.want+"\n" {
				t.Errorf("body = %q, want %q", body, "  "+tc.want+"\n")
			}
		})
	}
}

func TestReadShowsADeletedThreadRoot(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages", http.StatusOK, `{"data":{"items":[{"id":"`+msgRoot+
		`","deleted":true,"author":null,"content":"","createdAt":"2026-12-24T08:15:00Z"}],"hasOlder":false}}`)
	out, _, err := runCLI(t, "", "chat", "read", chanGeneral)
	if err != nil || !strings.HasSuffix(out, "  (deleted)  "+msgRoot+"\n") {
		t.Errorf("out = %q, err = %v", out, err)
	}
}

func TestReadPointsToTheThreadOfADeletedMessageByItsOwnID(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages", http.StatusOK, `{"data":{"items":[{"id":"`+msgRoot+
		`","deleted":true,"author":null,"content":"","createdAt":"2026-12-24T08:15:00Z",`+
		`"thread":{"threadId":"`+threadID+`","messageCount":3}}],"hasOlder":false}}`)
	out, _, err := runCLI(t, "", "chat", "read", chanGeneral)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "(deleted)  "+msgRoot) || !strings.Contains(out, "--thread "+threadID+"]") {
		t.Errorf("out = %s", out)
	}
}

// threadJSON is thread threadID in channel, whose first message was deleted.
func threadJSON(channel string) string {
	return `{"data":{"id":"` + threadID + `","channelId":"` + channel + `","rootMessageId":"` + msgRoot + `"}}`
}

func TestReadThreadByItsOwnIDReadsTheThread(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages/"+threadID, http.StatusNotFound, `{}`)
	api.Respond("GET /chat/threads/"+threadID, http.StatusOK, threadJSON(chanGeneral))
	api.Respond("GET /chat/threads/"+threadID+"/messages", http.StatusOK, pageJSON)
	if _, _, err := runCLI(t, "", "chat", "read", chanGeneral, "--thread", threadID); err != nil {
		t.Fatal(err)
	}
	wantCalls(t, api, "GET /chat/messages/"+threadID, "GET /chat/threads/"+threadID, "GET /chat/threads/"+threadID+"/messages")
}

func TestSendThreadOfAnotherChannelByItsOwnIDSendsNothing(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages/"+threadID, http.StatusNotFound, `{}`)
	api.Respond("GET /chat/threads/"+threadID, http.StatusOK, threadJSON(chanReleases))
	_, _, err := runCLI(t, "", "chat", "send", chanGeneral, "On it", "--thread", threadID)
	if err == nil || !strings.Contains(err.Error(), "is not in channel "+chanGeneral) {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api, "GET /chat/messages/"+threadID, "GET /chat/threads/"+threadID)
}

func TestSendThreadOfAnUnknownIDIsNotFound(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages/"+msgRoot, http.StatusNotFound, `{}`)
	api.Respond("GET /chat/threads/"+msgRoot, http.StatusNotFound, `{}`)
	_, _, err := runCLI(t, "", "chat", "send", chanGeneral, "On it", "--thread", msgRoot)
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "no message or thread "+msgRoot) {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api, "GET /chat/messages/"+msgRoot, "GET /chat/threads/"+msgRoot)
}

func TestSendThreadLookupFailureSendsNothing(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages/"+msgRoot, http.StatusForbidden, `{}`)
	_, _, err := runCLI(t, "", "chat", "send", chanGeneral, "On it", "--thread", msgRoot)
	if client.ExitCode(err) != 3 {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api, "GET /chat/messages/"+msgRoot)
}

func TestSendThreadThatIsNoIDMakesNoCall(t *testing.T) {
	api := newChatAPI(t)
	_, _, err := runCLI(t, "", "chat", "send", chanGeneral, "On it", "--thread", "first")
	if err == nil || !strings.Contains(err.Error(), `--thread takes a message id, not "first"`) {
		t.Fatalf("err = %v", err)
	}
	wantCalls(t, api)
}

func TestSendThreadOfAReplyStaysInItsThread(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages/"+msgReply, http.StatusOK, `{"data":{"id":"`+msgReply+`","channelId":"`+chanGeneral+
		`","threadId":"`+threadID+`","content":"x","thread":null}}`)
	var got sentRequest
	handleSend(t, api, &got)
	if _, _, err := runCLI(t, "", "chat", "send", chanGeneral, "On it", "--thread", msgReply); err != nil {
		t.Fatal(err)
	}
	if got.ThreadID != threadID {
		t.Errorf("sent = %+v", got)
	}
	wantCalls(t, api, "GET /chat/messages/"+msgReply, "POST /chat/messages")
}

func TestSendAndDMWithoutARecipientMakeNoCall(t *testing.T) {
	for _, tc := range []struct{ verb, arg, want string }{
		{"send", "", "a channel name or id is required"},
		{"send", "#", "a channel name or id is required"},
		{"dm", " ", "a member e-mail, name or user id is required"},
	} {
		api := newChatAPI(t)
		_, _, err := runCLI(t, "", "chat", tc.verb, tc.arg, "hi")
		if err == nil || !strings.Contains(err.Error(), tc.want) {
			t.Errorf("%s %q: err = %v", tc.verb, tc.arg, err)
		}
		wantCalls(t, api)
	}
}

func TestDMByUserIDReadsNoMembers(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("POST /chat/direct", http.StatusOK, `{"data":{"id":"`+directID+`"}}`)
	var got sentRequest
	handleSend(t, api, &got)
	if _, _, err := runCLI(t, "", "chat", "dm", userAda, "hi"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("POST /chat/direct").Body; body != `{"userId":"`+userAda+`"}` || got.ChannelID != directID {
		t.Errorf("direct body = %s, sent = %+v", body, got)
	}
	wantCalls(t, api, "POST /chat/direct", "POST /chat/messages")
}

func TestDMByExactNameWinsOverOneWithOtherCase(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/members", http.StatusOK, `{"data":[`+
		`{"userId":"`+userBob1+`","firstName":"bob","lastName":"stone","email":"bob@example.com"},`+
		`{"userId":"`+userBob2+`","firstName":"Bob","lastName":"Stone","email":"bob2@example.com"}]}`)
	api.Respond("POST /chat/direct", http.StatusOK, `{"data":{"id":"`+directID+`"}}`)
	var got sentRequest
	handleSend(t, api, &got)
	if _, _, err := runCLI(t, "", "chat", "dm", "Bob Stone", "hi"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("POST /chat/direct").Body; body != `{"userId":"`+userBob2+`"}` {
		t.Errorf("direct body = %s", body)
	}
	wantCalls(t, api, "GET /chat/members", "POST /chat/direct", "POST /chat/messages")
}
