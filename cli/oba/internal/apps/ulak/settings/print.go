package settings

import (
	"encoding/json"
	"fmt"
	"io"
	"sort"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// Print writes the settings as a KEY, VALUE table in key order. A string shows its text, any
// other value its JSON. Both come from the API, so they pass through guardrail.OneLine.
func Print(out io.Writer, values map[string]json.RawMessage) error {
	keys := make([]string, 0, len(values))
	for key := range values {
		keys = append(keys, key)
	}
	sort.Strings(keys)
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KEY\tVALUE")
	for _, key := range keys {
		_, _ = fmt.Fprintf(w, "%s\t%s\n", guardrail.OneLine(key), guardrail.OneLine(display(values[key])))
	}
	return w.Flush()
}

// display is the text of a string value, or the JSON of any other value as the API sent it.
func display(value json.RawMessage) string {
	var text string
	if json.Unmarshal(value, &text) == nil {
		return text
	}
	return string(value)
}
