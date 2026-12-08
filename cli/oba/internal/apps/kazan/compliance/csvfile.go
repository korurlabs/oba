package compliance

import (
	"encoding/csv"
	"errors"
	"fmt"
	"io"
	"strings"
)

// csvRecord is one data line of an import file: its line number, counted from 1 with the header as
// line 1, and its values by column name, trimmed.
type csvRecord struct {
	Line   int
	Values map[string]string
}

// get is the value of the first of names the file has, or "".
func (r csvRecord) get(names ...string) string {
	for _, name := range names {
		if v, ok := r.Values[name]; ok {
			return v
		}
	}
	return ""
}

// csvColumn is a column an import reads: its name and the other names it may have in the file.
type csvColumn struct {
	Name     string
	Aliases  []string
	Required bool
}

// ImportError refuses a whole import file: every bad row is listed and nothing is written.
type ImportError struct {
	What     string
	Problems []string
}

func (e *ImportError) Error() string {
	return fmt.Sprintf("the %s file has %d problem(s); nothing was changed:\n  %s",
		e.What, len(e.Problems), strings.Join(e.Problems, "\n  "))
}

// readCSV reads an RFC 4180 file (quoted fields may hold commas and newlines) with a header row.
// Column names are matched with case ignored, after a byte order mark; an alias is read as the
// column's name. A required column missing from the header, or a column named twice, refuses the
// file. Blank lines are skipped. Columns the import does not know are ignored.
func readCSV(r io.Reader, what string, columns []csvColumn) ([]csvRecord, error) {
	reader := csv.NewReader(r)
	reader.FieldsPerRecord = -1
	header, err := reader.Read()
	if errors.Is(err, io.EOF) {
		return nil, fmt.Errorf("the %s file is empty: it needs a header row", what)
	}
	if err != nil {
		return nil, fmt.Errorf("failed to read the %s file: %w", what, err)
	}
	canonical := map[string]string{}
	for _, col := range columns {
		canonical[col.Name] = col.Name
		for _, alias := range col.Aliases {
			canonical[alias] = col.Name
		}
	}
	index := map[string]int{}
	for i, raw := range header {
		name := strings.ToLower(strings.TrimSpace(strings.TrimPrefix(raw, "\ufeff")))
		if c, ok := canonical[name]; ok {
			name = c
		}
		if _, seen := index[name]; seen {
			return nil, fmt.Errorf("the header of the %s file names column %s twice", what, name)
		}
		index[name] = i
	}
	var missing []string
	for _, col := range columns {
		if _, ok := index[col.Name]; col.Required && !ok {
			missing = append(missing, col.Name)
		}
	}
	if len(missing) > 0 {
		return nil, fmt.Errorf("the header of the %s file has no column %s", what, strings.Join(missing, ", "))
	}
	var records []csvRecord
	for {
		record, err := reader.Read()
		if errors.Is(err, io.EOF) {
			return records, nil
		}
		if err != nil {
			return nil, fmt.Errorf("failed to read the %s file: %w", what, err)
		}
		line, _ := reader.FieldPos(0)
		blank := true
		values := map[string]string{}
		for _, col := range columns {
			i, ok := index[col.Name]
			if !ok {
				continue
			}
			v := ""
			if i < len(record) {
				v = strings.TrimSpace(record[i])
			}
			if v != "" {
				blank = false
			}
			values[col.Name] = v
		}
		if blank {
			continue
		}
		records = append(records, csvRecord{Line: line, Values: values})
	}
}

// splitList reads a ;-separated list of a cell, trimmed, without empty entries.
func splitList(cell string) []string {
	var out []string
	for _, part := range strings.Split(cell, ";") {
		if part = strings.TrimSpace(part); part != "" {
			out = append(out, part)
		}
	}
	return out
}
