package documentfolder

import (
	"bytes"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func folder(id, parent, name string) client.DocumentFolder {
	f := client.DocumentFolder{ID: id, Name: name}
	if parent != "" {
		f.ParentID = &parent
	}
	return f
}

func treeOrder(rows []TreeRow) string {
	parts := make([]string, 0, len(rows))
	for _, r := range rows {
		parts = append(parts, strings.Repeat(">", r.Depth)+r.Folder.ID)
	}
	return strings.Join(parts, " ")
}

func TestTreeNestsChildrenSortedByNameCaseIgnored(t *testing.T) {
	rows := Tree([]client.DocumentFolder{
		folder("c", "a", "zeta"),
		folder("a", "", "Legal"),
		folder("b", "", "contracts"),
		folder("d", "a", "Alpha"),
		folder("e", "d", "2026"),
	})
	if got, want := treeOrder(rows), "b a >d >>e >c"; got != want {
		t.Errorf("tree = %q, want %q", got, want)
	}
}

func TestTreeKeepsFoldersWithMissingParentOrLoopAtRoot(t *testing.T) {
	rows := Tree([]client.DocumentFolder{
		folder("a", "gone", "Orphan"),
		folder("x", "y", "Loop x"),
		folder("y", "x", "Loop y"),
		folder("s", "s", "Self"),
	})
	if got, want := treeOrder(rows), "a s x >y"; got != want {
		t.Errorf("tree = %q, want %q", got, want)
	}
}

func TestPrintListIndentsAndCounts(t *testing.T) {
	root, child := folder("f1", "", "Legal\tNL"), folder("f2", "f1", "NDA")
	root.DocumentCount, child.DocumentCount = 3, 0
	var out bytes.Buffer
	if err := PrintList(&out, []client.DocumentFolder{child, root}); err != nil {
		t.Fatal(err)
	}
	want := "NAME      DOCUMENTS  ID\n" +
		"Legal NL  3          f1\n" +
		"  NDA     0          f2\n"
	if out.String() != want {
		t.Errorf("out =\n%q\nwant\n%q", out.String(), want)
	}
}

func TestPrintListEmpty(t *testing.T) {
	var out bytes.Buffer
	if err := PrintList(&out, nil); err != nil {
		t.Fatal(err)
	}
	if out.String() != "No document folders.\n" {
		t.Errorf("out = %q", out.String())
	}
}
