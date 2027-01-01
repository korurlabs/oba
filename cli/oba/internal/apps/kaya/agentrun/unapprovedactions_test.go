package agentrun

import (
	"encoding/json"
	"reflect"
	"strings"
	"testing"
)

// unreadableActions is the whole refusal of actions that cannot be read.
const unreadableActions = "the refused and expired actions of the brief cannot be read; " +
	"the run has started and can be ended with 'oba kaya agent-run fail'"

// TestWithReadableUnapprovedActions checks that every text and name of the actions is marked at any
// depth, and that nothing else of the brief gets another value.
func TestWithReadableUnapprovedActions(t *testing.T) {
	hostile := encoded(t, hostileCharacters)
	marked := encoded(t, markedCharacters)
	// Each case is written once: H stands for the hostile text and comes back as the marked one, and
	// K stands for a hostile text that must stay.
	for name, data := range map[string]string{
		"a refusal": `{"unapprovedActions":{"notice":H,"entries":[{"proposalId":H,"proposedAt":H,"kind":H,` +
			`"values":{"campaign":H,H:"sample-campaign"},"reason":H,"outcome":H,"refusalReason":H,"decidedAt":H}]}}`,
		"an expiry": `{"unapprovedActions":{"entries":[{"kind":"ADS_CAMPAIGN_PAUSE","reason":H,"outcome":"EXPIRED",` +
			`"refusalReason":null,"decidedAt":null}]}}`,
		"unknown later fields": `{"unapprovedActions":{"text":H,"list":[H,[H]],"object":{"a":{H:H}},` +
			`"entries":[{"text":H,"list":[H,[H]],"object":{"a":{H:H}}}]}}`,
		"numbers, booleans and null": `{"unapprovedActions":{"entries":[{"more":[12345678901234567890,1.50,true,false,null,H]}]}}`,
		"unrelated fields": `{"goal":K,"big":12345678901234567890,"journal":{"notice":K,"entries":[{"reason":K,K:1.50}]},` +
			`"unapprovedActions":{"entries":[{"reason":H}]}}`,
		"the name in two spellings": `{"UnapprovedActions":{"entries":[{"reason":H}]},"UNAPPROVEDACTIONS":{"entries":[{"reason":H}]}}`,
		"the name in title case":    `{"UnapprovedActions":{"entries":[{"reason":H}]}}`,
		"the name in upper case":    `{"UNAPPROVEDACTIONS":{"entries":[{"reason":H}]}}`,
		"one spelling null":         `{"unapprovedActions":null,"UNAPPROVEDACTIONS":{"entries":[{"reason":H}]}}`,
		"empty list":                `{"unapprovedActions":{"entries":[]}}`,
		"null list":                 `{"unapprovedActions":{"entries":null}}`,
		"empty object":              `{"unapprovedActions":{}}`,
		"null and empty entry":      `{"unapprovedActions":{"entries":[null,{}]}}`,
		"visible text":              `{"unapprovedActions":{"entries":[{"reason":"<b> & caf\u00e9\n\ttwo"}]}}`,
	} {
		t.Run(name, func(t *testing.T) {
			got, err := WithReadableUnapprovedActions(json.RawMessage(strings.NewReplacer("H", hostile, "K", hostile).Replace(data)))
			if err != nil {
				t.Fatal(err)
			}
			want := strings.NewReplacer("H", marked, "K", hostile).Replace(data)
			if !reflect.DeepEqual(decoded(t, string(got)), decoded(t, want)) {
				t.Errorf("got  %+q\nwant %+q", got, want)
			}
		})
	}
}

// TestWithReadableUnapprovedActionsRepeated checks that a repeated name keeps its last value, which
// is marked, and that a text which is marked already stays the same.
func TestWithReadableUnapprovedActionsRepeated(t *testing.T) {
	const want = `{"unapprovedActions":{"entries":[{"reason":"last` + "\u27e8U+202E\u27e9" + `"}]}}`
	for name, data := range map[string]string{
		"reason":         `{"unapprovedActions":{"entries":[{"reason":"first\u202e","reason":"last\u202e"}]}}`,
		"entries":        `{"unapprovedActions":{"entries":[{"kind":"first"}],"entries":[{"reason":"last\u202e"}]}}`,
		"whole field":    `{"unapprovedActions":{"notice":"first"},"unapprovedActions":{"entries":[{"reason":"last\u202e"}]}}`,
		"already marked": want,
	} {
		t.Run(name, func(t *testing.T) {
			got, err := WithReadableUnapprovedActions(json.RawMessage(data))
			if err != nil || string(got) != want {
				t.Errorf("got %+q, %v, want %+q", got, err, want)
			}
		})
	}
}

// TestWithReadableUnapprovedActionsUntouched checks that a brief without the actions comes back byte
// for byte.
func TestWithReadableUnapprovedActionsUntouched(t *testing.T) {
	for name, data := range map[string]string{
		"absent":             `{ "goal": "<b>\u202e` + "\u202e" + `", "runId": "r" }`,
		"null":               `{ "runId": "r", "unapprovedActions": null, "goal": "<b>` + "\u202e" + `" }`,
		"null in upper case": `{ "UNAPPROVEDACTIONS": null, "goal": "\u202e" }`,
	} {
		t.Run(name, func(t *testing.T) {
			got, err := WithReadableUnapprovedActions(json.RawMessage(data))
			if err != nil || string(got) != data {
				t.Errorf("got %+q, %v, want %+q", got, err, data)
			}
		})
	}
}

// TestWithReadableUnapprovedActionsRefused checks that a brief whose actions cannot be marked without
// loss is refused as a whole, with a fixed text that repeats nothing of it.
func TestWithReadableUnapprovedActionsRefused(t *testing.T) {
	const (
		end       = "; the run has started and can be ended with 'oba kaya agent-run fail'"
		noObject  = "the brief is not a JSON object" + end
		sameNames = "unapprovedActions: the refused and expired actions of the brief hold two names " +
			"that are the same once their hidden characters are marked" + end
		collision = `{"campaign\u202e":"a","campaign` + "\u27e8U+202E\u27e9" + `":"b"}`
	)
	for name, tc := range map[string]struct{ data, want string }{
		"two value names":    {`{"unapprovedActions":{"entries":[{"values":` + collision + `}]}}`, sameNames},
		"two unknown names":  {`{"unapprovedActions":{"more":{"deep":[` + collision + `]}}}`, sameNames},
		"a list":             {`["campaign\u202e"]`, noObject},
		"a text":             {`"campaign\u202e"`, noObject},
		"a brief cut short":  {`{"campaign\u202e"`, noObject},
		"no data whatsoever": {``, noObject},
	} {
		t.Run(name, func(t *testing.T) {
			got, err := WithReadableUnapprovedActions(json.RawMessage(tc.data))
			if got != nil || err == nil || err.Error() != tc.want {
				t.Errorf("got %+q, %v, want the error %q", got, err, tc.want)
			}
		})
	}
}

// TestBriefUnapprovedActions checks what a brief decodes to, and that the --json output holds the
// same actions, also when a name is repeated.
func TestBriefUnapprovedActions(t *testing.T) {
	const first = `{"proposalId":"p1","kind":"FIRST","values":{"old":"1"},"refusalReason":"first","decidedAt":"d1"}`
	last := &UnapprovedActions{Entries: []UnapprovedAction{{Kind: "LAST", Values: map[string]string{"new": "2"}}}}
	for name, tc := range map[string]struct {
		data string
		want *UnapprovedActions
	}{
		"absent":       {`{}`, nil},
		"null":         {`{"unapprovedActions":null}`, nil},
		"empty object": {`{"unapprovedActions":{}}`, &UnapprovedActions{}},
		"empty list":   {`{"unapprovedActions":{"entries":[]}}`, &UnapprovedActions{Entries: []UnapprovedAction{}}},
		"a refusal and an expiry": {
			`{"unapprovedActions":{"notice":"n","entries":[{"proposalId":"p2","proposedAt":"t2","kind":"ADS_CAMPAIGN_PAUSE",` +
				`"values":{"campaign":"sample-campaign"},"reason":"r2","outcome":"REFUSED","refusalReason":"no","decidedAt":"d2"},` +
				`{"proposalId":"p1","outcome":"EXPIRED","refusalReason":null,"decidedAt":null}]}}`,
			&UnapprovedActions{Entries: []UnapprovedAction{
				{
					ProposalID: "p2", ProposedAt: "t2", Kind: "ADS_CAMPAIGN_PAUSE", Values: map[string]string{"campaign": "sample-campaign"},
					Reason: "r2", Outcome: "REFUSED", RefusalReason: "no", DecidedAt: "d2",
				},
				{ProposalID: "p1", Outcome: "EXPIRED"},
			}},
		},
		"entries twice":               {`{"unapprovedActions":{"entries":[` + first + `],"entries":[{"kind":"LAST","values":{"new":"2"}}]}}`, last},
		"values twice":                {`{"unapprovedActions":{"entries":[{"kind":"LAST","values":{"old":"1"},"values":{"new":"2"}}]}}`, last},
		"the field twice":             {`{"unapprovedActions":{"entries":[` + first + `]},"unapprovedActions":{"entries":[{"kind":"LAST","values":{"new":"2"}}]}}`, last},
		"the field twice, last empty": {`{"unapprovedActions":{"entries":[` + first + `]},"unapprovedActions":{}}`, &UnapprovedActions{}},
	} {
		t.Run(name, func(t *testing.T) {
			readable, err := WithReadableUnapprovedActions(json.RawMessage(tc.data))
			if err != nil {
				t.Fatal(err)
			}
			for source, data := range map[string]json.RawMessage{"the brief": json.RawMessage(tc.data), "--json": readable} {
				brief, err := parseData[Brief](data, "brief")
				if err != nil {
					t.Fatal(err)
				}
				if !reflect.DeepEqual(brief.UnapprovedActions, tc.want) {
					t.Errorf("%s: got %+v, want %+v", source, brief.UnapprovedActions, tc.want)
				}
			}
		})
	}
}

// TestBriefUnapprovedActionsUnreadable checks that the refusal of actions of a wrong shape is exactly
// the fixed text, so neither their texts nor the names an agent chose reach the terminal.
func TestBriefUnapprovedActionsUnreadable(t *testing.T) {
	for name, actions := range map[string]string{
		"a text for the object": `"secret\u202e"`,
		"an object for a list":  `{"entries":{"secret\u202e":"secret\u202e"}}`,
		"a number for a value":  `{"entries":[{"values":{"secret\u202e":1}}]}`,
		"a list for a reason":   `{"entries":[{"reason":["secret\u202e"]}]}`,
	} {
		t.Run(name, func(t *testing.T) {
			_, err := parseData[Brief](json.RawMessage(`{"unapprovedActions":`+actions+`}`), "brief")
			if want := "failed to parse the brief: " + unreadableActions; err == nil || err.Error() != want {
				t.Errorf("got %+q, want %q", err, want)
			}
		})
	}
}
