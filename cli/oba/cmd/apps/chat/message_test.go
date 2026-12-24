package chat

import (
	"encoding/json"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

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
	for _, want := range []string{"  Release is out, thanks @Bob Stone!\n", "  Great\n", "[1 files]"} {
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
		"members added":            {system("MEMBERS_ADDED", bob+`,"u-9"`, ""), "  [added Bob Stone, u-9]\n"},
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
				`:{"userId":`+bob+`,"firstName":"Bob","lastName":"Stone"}},`+tc.fields+`}],"hasOlder":false}}`)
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

func TestReadShowsADeletedThreadRoot(t *testing.T) {
	api := newChatAPI(t)
	api.Respond("GET /chat/messages", http.StatusOK, `{"data":{"items":[{"id":"`+msgRoot+
		`","deleted":true,"author":null,"content":"","createdAt":"2026-12-24T08:15:00Z"}],"hasOlder":false}}`)
	out, _, err := runCLI(t, "", "chat", "read", chanGeneral)
	if err != nil || !strings.HasSuffix(out, "  (deleted)  "+msgRoot+"\n") {
		t.Errorf("out = %q, err = %v", out, err)
	}
}
