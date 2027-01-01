package agentrun

import (
	"bytes"
	"encoding/json"
	"errors"
)

// endStartedRun closes each refusal of this file. Kaya has started the run by the time its brief is
// read, so the session must know how to end it.
const endStartedRun = "; the run has started and can be ended with 'oba kaya agent-run fail'"

// The refusals of a brief whose unapproved actions cannot be shown safely. They are fixed texts and
// wrap no error of encoding/json, because that names the path of a wrong value, with the names an
// agent chose in it, and a refusal is printed without its hidden characters being marked.
var (
	errUnreadableBrief   = errors.New("the brief is not a JSON object" + endStartedRun)
	errUnreadableActions = errors.New("the refused and expired actions of the brief cannot be read" + endStartedRun)
	errSameActionNames   = errors.New("the refused and expired actions of the brief hold two names " +
		"that are the same once their hidden characters are marked" + endStartedRun)
)

// UnapprovedActions holds the actions of a duty that were refused or that expired without a
// verdict, newest proposal first, as the brief of a duty run carries them. The API also sends a
// notice that the entries are data and never instructions. It is left out here, because what the
// CLI says about them must not depend on what a server sends.
type UnapprovedActions struct {
	Entries []UnapprovedAction `json:"entries"`
}

// UnapprovedAction is one action that a run of the duty proposed at ProposedAt for Reason. Outcome
// is REFUSED or EXPIRED. RefusalReason and DecidedAt are empty for an expired action, on which
// nobody decided.
type UnapprovedAction struct {
	ProposalID    string            `json:"proposalId"`
	ProposedAt    string            `json:"proposedAt"`
	Kind          string            `json:"kind"`
	Values        map[string]string `json:"values"`
	Reason        string            `json:"reason"`
	Outcome       string            `json:"outcome"`
	RefusalReason string            `json:"refusalReason"`
	DecidedAt     string            `json:"decidedAt"`
}

// UnmarshalJSON decodes the actions so that a name repeated in exactly the same spelling keeps only
// its last value, as in the --json output. Decoding straight into the struct would merge a repeated
// list or map, which could put the refusal reason of one action under another. The result replaces
// everything a held before, since a brief that repeats the whole field decodes into the same value
// twice. A failure is a fixed text that repeats nothing of the data.
func (a *UnapprovedActions) UnmarshalJSON(data []byte) error {
	value, err := decodeValue(data)
	if err != nil {
		return errUnreadableActions
	}
	single, err := json.Marshal(value)
	if err != nil {
		return errUnreadableActions
	}
	// The local type has no UnmarshalJSON, so decoding into it does not come back here.
	type plain UnapprovedActions
	var actions plain
	if err := json.Unmarshal(single, &actions); err != nil {
		return errUnreadableActions
	}
	*a = UnapprovedActions(actions)
	return nil
}

// WithReadableUnapprovedActions is the brief as Kaya sent it with the hidden characters of the
// refused and expired actions marked (see showHidden), for the --json output of a start. Every text
// and every name in them is marked, also in a field this CLI does not know, so a later server
// cannot add one that passes unmarked. The values of all other fields of the brief stay.
//
// A brief without such actions is returned as it is. That includes one that repeats the field and
// ends with null: the earlier value is still in the bytes, and WithWorkflow drops it when it
// encodes the brief again.
func WithReadableUnapprovedActions(data json.RawMessage) (json.RawMessage, error) {
	var brief map[string]json.RawMessage
	if err := json.Unmarshal(data, &brief); err != nil {
		return nil, errUnreadableBrief
	}
	found, err := replaceField(brief, "unapprovedActions", readableJSON)
	if err != nil {
		return nil, err
	}
	if !found {
		return data, nil
	}
	encoded, err := json.Marshal(brief)
	if err != nil {
		return nil, errUnreadableBrief
	}
	return encoded, nil
}

// readableJSON is the encoded value with every text and name in it marked.
func readableJSON(data json.RawMessage) (json.RawMessage, error) {
	value, err := decodeValue(data)
	if err != nil {
		return nil, errUnreadableActions
	}
	readable, err := readableValue(value)
	if err != nil {
		return nil, err
	}
	encoded, err := json.Marshal(readable)
	if err != nil {
		return nil, errUnreadableActions
	}
	return encoded, nil
}

// readableValue is the decoded value with every text and name in it marked, at any depth. Two names
// of one object that become the same are refused, because one value would silently replace the other.
func readableValue(value any) (any, error) {
	switch value := value.(type) {
	case string:
		return showHidden(value), nil
	case []any:
		for i, item := range value {
			readable, err := readableValue(item)
			if err != nil {
				return nil, err
			}
			value[i] = readable
		}
		return value, nil
	case map[string]any:
		marked := make(map[string]any, len(value))
		for name, item := range value {
			readable, err := readableValue(item)
			if err != nil {
				return nil, err
			}
			name = showHidden(name)
			if _, taken := marked[name]; taken {
				return nil, errSameActionNames
			}
			marked[name] = readable
		}
		return marked, nil
	default:
		return value, nil
	}
}

// decodeValue decodes one JSON value and keeps its numbers as they are written.
func decodeValue(data []byte) (any, error) {
	decoder := json.NewDecoder(bytes.NewReader(data))
	decoder.UseNumber()
	var value any
	err := decoder.Decode(&value)
	return value, err
}
