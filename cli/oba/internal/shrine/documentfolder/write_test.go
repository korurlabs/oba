package documentfolder

import (
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const folderID = "f0000000-0000-4000-8000-000000000001"

func TestParseIDTrimsAndRefusesANonID(t *testing.T) {
	if id, err := ParseID(" " + folderID + " "); err != nil || id != folderID {
		t.Errorf("id %q err %v", id, err)
	}
	if _, err := ParseID("Legal"); err == nil || !strings.Contains(err.Error(), "oba document folder list") {
		t.Errorf("err = %v", err)
	}
}

func TestCheckNameTrimsAndAppliesTheAPIRules(t *testing.T) {
	if name, err := CheckName("  Legal  "); err != nil || name != "Legal" {
		t.Errorf("name %q err %v", name, err)
	}
	refused := map[string]string{
		"empty":           "   ",
		"slash":           "a/b",
		"backslash":       `a\b`,
		"256 characters":  strings.Repeat("a", 256),
		"128 emoji (256)": strings.Repeat("\U0001F4C1", 128),
		"spaces then 256": " " + strings.Repeat("a", 256) + " ",
	}
	for label, name := range refused {
		if _, err := CheckName(name); err == nil {
			t.Errorf("%s: want an error", label)
		}
	}
	for _, name := range []string{strings.Repeat("a", 255), strings.Repeat("\U0001F4C1", 127)} {
		if _, err := CheckName(name); err != nil {
			t.Errorf("%d runes: %v", len([]rune(name)), err)
		}
	}
}

func TestCreateRequestSendsTheRootAsNoParent(t *testing.T) {
	req, err := createRequest(" Legal ", "")
	if err != nil || req.Name != "Legal" || req.ParentID != nil {
		t.Errorf("req %+v err %v", req, err)
	}
	req, err = createRequest("NDA", " "+folderID)
	if err != nil || req.ParentID == nil || *req.ParentID != folderID {
		t.Errorf("req %+v err %v", req, err)
	}
	if err := CheckCreate("NDA", "Legal"); err == nil || !strings.Contains(err.Error(), "--parent") {
		t.Errorf("err = %v", err)
	}
}

func TestLabelQuotesTheNameOnOneLine(t *testing.T) {
	if got := Label(client.DocumentFolder{ID: folderID, Name: "Le\ngal"}); got != `"Le gal" (`+folderID+")" {
		t.Errorf("label = %s", got)
	}
	if got := Label(client.DocumentFolder{ID: folderID}); got != folderID {
		t.Errorf("label = %s", got)
	}
}
