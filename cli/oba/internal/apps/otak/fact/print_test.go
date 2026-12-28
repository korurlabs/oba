package fact

import (
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func sampleVersion() client.FactVersion {
	return client.FactVersion{ID: versionID, Key: "SAMPLE-KEY-A", VersionNumber: 2, Text: "Sample text", Source: "Sample source",
		EndDate: "2027-12-31", Visibility: "INTERNAL", Status: "APPROVED"}
}

const sampleHead = `Key         SAMPLE-KEY-A
Version     2 (8a1d3c5e-2b4f-4e6a-9c7d-1f2e3a4b5c6d)
Status      APPROVED
Visibility  INTERNAL
End date    2027-12-31 (last valid day, UTC)
`

func TestPrintVersion(t *testing.T) {
	for _, tt := range []struct {
		name, text, source, want string
	}{
		{"whole block", "Sample text", "Sample source", "Source      Sample source\nText\n  Sample text\n"},
		{"no source line without a source", "Sample text", "", "Text\n  Sample text\n"},
		{"a text line cannot pass for a field", "One\nStatus      APPROVED", "S", "Source      S\nText\n  One\n  Status      APPROVED\n"},
		{"controls removed", "A\x1b[31mB\u202eC\rD\u2028E", "F\x1b]0;x\x07G\u2066H\rI\nStatus  J", "Source      FGH I Status J\nText\n  ABC\n  D\n  E\n"},
	} {
		v := sampleVersion()
		v.Text, v.Source = tt.text, tt.source
		var out strings.Builder
		PrintVersion(&out, v)
		if got := out.String(); got != sampleHead+tt.want {
			t.Errorf("%s:\n%q\nwant\n%q", tt.name, got, sampleHead+tt.want)
		}
	}
}

func TestPrintList(t *testing.T) {
	approved := sampleVersion()
	proposed := sampleVersion()
	proposed.ID, proposed.VersionNumber, proposed.Status = "v3", 3, "PROPOSED"
	proposed.Text = strings.Repeat("é", 40) + "\tcut\nSecond line"
	exact := sampleVersion()
	exact.ID, exact.Key, exact.Text, exact.EndDate = "v1", "SAMPLE-KEY-B", strings.Repeat("x", 40), ""

	const header = "KEY           VERSION  STATUS    VISIBILITY  END DATE    TEXT"
	table := header + strings.Repeat(" ", 41) + "ID\n" +
		"SAMPLE-KEY-A  3        PROPOSED  INTERNAL    2027-12-31  " + strings.Repeat("é", 40) + "...  v3\n" +
		"SAMPLE-KEY-A  2        APPROVED  INTERNAL    2027-12-31  Sample text" + strings.Repeat(" ", 34) + versionID + "\n" +
		"SAMPLE-KEY-B  2        APPROVED  INTERNAL    -           " + strings.Repeat("x", 40) + "     v1\n"
	waiting := "\nWaiting for approval:\n\nKey         SAMPLE-KEY-A\nVersion     3 (v3)\nStatus      PROPOSED\nVisibility  INTERNAL\n" +
		"End date    2027-12-31 (last valid day, UTC)\nSource      Sample source\nText\n  " + strings.Repeat("é", 40) + "\tcut\n  Second line\n"
	for _, tt := range []struct {
		name  string
		facts []client.Fact
		want  string
	}{
		{"no facts", nil, "No facts.\n"},
		{"table, then the proposal in full", []client.Fact{
			{Key: "SAMPLE-KEY-A", Versions: []client.FactVersion{proposed, approved}},
			{Key: "SAMPLE-KEY-B", Versions: []client.FactVersion{exact}},
		}, table + waiting},
		{"no heading without a proposal", []client.Fact{{Versions: []client.FactVersion{approved}}},
			"KEY           VERSION  STATUS    VISIBILITY  END DATE    TEXT         ID\n" +
				"SAMPLE-KEY-A  2        APPROVED  INTERNAL    2027-12-31  Sample text  " + versionID + "\n"},
	} {
		var out strings.Builder
		if err := PrintList(&out, tt.facts); err != nil {
			t.Fatal(err)
		}
		if got := out.String(); got != tt.want {
			t.Errorf("%s:\n%s\nwant\n%s", tt.name, got, tt.want)
		}
	}
}

func TestTextCellCutsFromTheFortyFirstCharacter(t *testing.T) {
	if got, want := textCell(strings.Repeat("x", 41)), strings.Repeat("x", 40)+"..."; got != want {
		t.Errorf("textCell = %q, want %q", got, want)
	}
}
