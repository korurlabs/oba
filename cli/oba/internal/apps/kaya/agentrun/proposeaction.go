package agentrun

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"unicode/utf8"

	kayaclient "github.com/korurlabs/oba-cli/internal/apps/kaya/client"
)

// MaxActionValuesBytes is the most bytes ReadActionValues reads. It only protects the memory of
// this process and lies well above the largest values the API takes, so the API's own limits
// decide about any real file.
const MaxActionValuesBytes = 1 << 20

// The refusals of a values file. They are fixed texts, because an error of encoding/json quotes a
// part of the input.
const (
	valuesNotJSON   = "is not valid JSON; it must hold one object and nothing after it"
	valuesNotObject = "is not a JSON object"
)

// ActionProposal is the request body of a marketing action that a duty run proposes. Values stays
// as read: decoding it to texts would turn null into an empty text, drop a repeated name and
// change an unpaired surrogate, so the API would store something other than what the run wrote.
type ActionProposal struct {
	Kind        string          `json:"kind"`
	Values      json.RawMessage `json:"values"`
	Reason      string          `json:"reason"`
	Expectation string          `json:"expectation"`
}

// ReadActionValues reads the values of a proposed action from the file path, or from stdin when
// path is "-", and returns the bytes exactly as read. It refuses anything but one JSON object with
// distinct names and only texts as values, before a call is made for it. The number of values and
// the shape of a name and a text are left to the API, whose rules a copy here could contradict.
//
// flag names the values in the errors. No error repeats the values or the path: a session may pass
// the values themselves where the path belongs, and a path can hold characters that control the
// terminal.
func ReadActionValues(flag, path string, stdin io.Reader) (json.RawMessage, error) {
	raw, err := readCapped(path, stdin)
	if err != nil {
		var pathErr *fs.PathError
		if errors.As(err, &pathErr) {
			return nil, fmt.Errorf("%s: %w", flag, pathErr.Err)
		}
		return nil, fmt.Errorf("%s: %w", flag, err)
	}
	if problem := actionValuesProblem(raw); problem != "" {
		source := "the file"
		if path == "-" {
			source = "stdin"
		}
		return nil, fmt.Errorf("%s: %s %s", flag, source, problem)
	}
	return raw, nil
}

// readCapped reads the file path, or stdin when path is "-", up to one byte over
// MaxActionValuesBytes. The extra byte shows that the source is too large, and stopping there keeps
// a huge file or an endless pipe out of memory.
func readCapped(path string, stdin io.Reader) ([]byte, error) {
	source := stdin
	if path != "-" {
		file, err := os.Open(path)
		if err != nil {
			return nil, err
		}
		defer func() { _ = file.Close() }()
		source = file
	}
	return io.ReadAll(io.LimitReader(source, MaxActionValuesBytes+1))
}

// actionValuesProblem says why raw cannot be the values of an action, or returns "" when it can.
func actionValuesProblem(raw []byte) string {
	switch {
	case len(raw) > MaxActionValuesBytes:
		return fmt.Sprintf("is over %d bytes, the most this command reads", MaxActionValuesBytes)
	case !utf8.Valid(raw):
		return "is not UTF-8 text"
	case !json.Valid(raw):
		return valuesNotJSON
	}
	decoder := json.NewDecoder(bytes.NewReader(raw))
	// An error here is valid JSON that Go cannot hold, such as the number 1e999, so not an object.
	if start, err := decoder.Token(); err != nil || start != json.Delim('{') {
		return valuesNotObject
	}
	seen := map[json.Token]bool{}
	for decoder.More() {
		name, err := decoder.Token()
		if err != nil {
			return valuesNotJSON
		}
		// The API may keep only one of two values with the same name without saying so.
		if seen[name] {
			return "holds the same name more than once"
		}
		seen[name] = true
		var value json.RawMessage
		if err := decoder.Decode(&value); err != nil {
			return valuesNotJSON
		}
		if !bytes.HasPrefix(value, []byte(`"`)) {
			return "holds a value that is not a text; write a number or a boolean in quotes"
		}
	}
	return ""
}

// ProposeAction stores proposal as an action of the run's duty, once the API has checked the fixed
// rules of its kind. The reviewer agent can judge a stored proposal; as of today an approval
// runs nothing. The API answers a stored proposal without data, so the result is nil, which --json
// prints as null. The call is never repeated: after a lost answer the action may be stored already,
// and Kaya then refuses the repeat with KAY_DTY_017, KAY_DTY_027, KAY_DTY_028 or KAY_DTY_029, so the
// caller would see a refusal for a stored action. The refusal with KAY_DTY_017 or KAY_DTY_028 carries
// proposableAgainFrom, the first moment at which a later run may propose the action again; for
// KAY_DTY_017 that holds only if the action got no verdict before then.
func ProposeAction(ctx context.Context, api *kayaclient.Client, runID string, proposal ActionProposal) (json.RawMessage, error) {
	data, err := api.AgentRunAction(ctx, runID, "action-proposals", proposal)
	if err != nil {
		return nil, refusal(err)
	}
	return data, nil
}
