package compliance

import (
	"encoding/csv"
	"errors"
	"fmt"
	"io"
	"strings"
)

// The columns of a mapping file. confidence is the reviewer's note on a link and may be missing;
// it is read but not sent.
const (
	columnControlKey = "control_key"
	columnISOID      = "iso_id"
	columnConfidence = "confidence"
)

// MappingRow is one line of a mapping file. Line counts from 1 with the header as line 1.
type MappingRow struct {
	Line       int
	ControlKey string
	ISOID      string
	Confidence string
}

// SkippedRow is a row the import leaves out: a clause id, which the catalogue does not hold yet.
type SkippedRow struct {
	Line       int    `json:"line"`
	ControlKey string `json:"controlKey"`
	ISOID      string `json:"isoId"`
}

// MappingError refuses a whole file: every bad row is listed and nothing is written.
type MappingError struct {
	Problems []string
}

func (e *MappingError) Error() string {
	return fmt.Sprintf("the mapping file has %d problem(s); nothing was changed:\n  %s",
		len(e.Problems), strings.Join(e.Problems, "\n  "))
}

// ParseMapping reads a mapping file: a header with the columns control_key and iso_id, in any
// order, optionally confidence, then one link per line. Values are trimmed; blank lines are
// skipped. It checks the layout only; ValidateMapping checks the values against the organization.
func ParseMapping(r io.Reader) ([]MappingRow, error) {
	reader := csv.NewReader(r)
	reader.FieldsPerRecord = -1
	reader.TrimLeadingSpace = true
	header, err := reader.Read()
	if errors.Is(err, io.EOF) {
		return nil, errors.New("the mapping file is empty: it needs the header control_key,iso_id,confidence")
	}
	if err != nil {
		return nil, fmt.Errorf("failed to read the mapping file: %w", err)
	}
	columns := map[string]int{}
	for i, name := range header {
		name = strings.ToLower(strings.TrimSpace(strings.TrimPrefix(name, "\ufeff")))
		if _, seen := columns[name]; seen {
			return nil, fmt.Errorf("the header names column %s twice", name)
		}
		columns[name] = i
	}
	for _, name := range []string{columnControlKey, columnISOID} {
		if _, ok := columns[name]; !ok {
			return nil, fmt.Errorf("the header has no column %s: it must be control_key,iso_id,confidence", name)
		}
	}
	field := func(record []string, name string) string {
		i, ok := columns[name]
		if !ok || i >= len(record) {
			return ""
		}
		return strings.TrimSpace(record[i])
	}
	var rows []MappingRow
	for {
		record, err := reader.Read()
		if errors.Is(err, io.EOF) {
			return rows, nil
		}
		if err != nil {
			return nil, fmt.Errorf("failed to read the mapping file: %w", err)
		}
		line, _ := reader.FieldPos(0)
		rows = append(rows, MappingRow{
			Line:       line,
			ControlKey: field(record, columnControlKey),
			ISOID:      field(record, columnISOID),
			Confidence: field(record, columnConfidence),
		})
	}
}
