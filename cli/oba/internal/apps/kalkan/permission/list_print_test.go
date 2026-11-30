package permission

import (
	"bytes"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestPrintList(t *testing.T) {
	var out bytes.Buffer
	err := PrintList(&out, []client.KalkanPermission{
		{ID: "g1", UserID: "u1", DisplayName: "Ada Lovelace", Level: "MANAGE"},
		{ID: "g2", GroupID: "grp", Level: "VIEW"},
	})
	if err != nil {
		t.Fatal(err)
	}
	want := "NAME          LEVEL   USER ID\n" +
		"Ada Lovelace  MANAGE  u1\n" +
		"-             VIEW    -\n"
	if out.String() != want {
		t.Errorf("out =\n%s\nwant\n%s", out.String(), want)
	}
}

func TestPrintListEmpty(t *testing.T) {
	var out bytes.Buffer
	if err := PrintList(&out, nil); err != nil {
		t.Fatal(err)
	}
	if out.String() != "No grants. Organization owners still hold MANAGE on every root.\n" {
		t.Errorf("out = %q", out.String())
	}
}
