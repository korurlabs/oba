package document

import (
	"bytes"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestListQuery(t *testing.T) {
	values, err := ListQuery{RelationID: relationID, Type: "contract", Language: "TR"}.query()
	if err != nil {
		t.Fatal(err)
	}
	if got, want := values.Encode(), "language=TR&relationId="+relationID+"&type=CONTRACT"; got != want {
		t.Errorf("query = %q, want %q", got, want)
	}
	if values, err := (ListQuery{}).query(); err != nil || len(values) != 0 {
		t.Errorf("empty query = %v, %v", values, err)
	}
}

func TestListQueryFolder(t *testing.T) {
	const folderID = "f0000000-0000-4000-8000-000000000001"
	for folder, want := range map[string]string{folderID: "folderId=" + folderID, "root": "rootOnly=true", " ": ""} {
		values, err := ListQuery{Folder: folder}.query()
		if err != nil || values.Encode() != want {
			t.Errorf("%q: query = %q, err %v, want %q", folder, values.Encode(), err, want)
		}
	}
	if err := (ListQuery{Folder: "Legal"}).Check(); err == nil || !strings.Contains(err.Error(), `--folder: invalid document folder ID "Legal"`) {
		t.Errorf("err = %v", err)
	}
}

func TestPrintListMarksMissingValues(t *testing.T) {
	var out bytes.Buffer
	if err := PrintList(&out, []client.Document{{ID: "d1", Title: "NDA", Type: "NDA", Language: "NL"}}); err != nil {
		t.Fatal(err)
	}
	lines := strings.Split(strings.TrimSpace(out.String()), "\n")
	if len(lines) != 2 || !strings.Contains(lines[1], "NDA    -     NDA   NL        -         -             -     -     no     0     -        d1") {
		t.Errorf("out =\n%s", out.String())
	}
}
