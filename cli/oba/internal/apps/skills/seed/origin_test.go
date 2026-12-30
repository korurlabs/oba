package seed

import (
	"strings"
	"testing"
)

func TestOriginRemote_isTheRawOriginWithCredentials(t *testing.T) {
	root := t.TempDir()
	git(t, root, "init", "-q")
	git(t, root, "remote", "add", "origin", "https://user:token@github.com/korurlabs/kara.git")

	got, err := OriginRemote(root)

	if err != nil || got != "https://user:token@github.com/korurlabs/kara.git" {
		t.Fatalf("got %q, err %v", got, err)
	}
	if CleanRemote(got) != "https://github.com/korurlabs/kara.git" {
		t.Fatalf("CleanRemote = %q", CleanRemote(got))
	}
}

func TestOriginRemote_withoutOriginNamesTheRoot(t *testing.T) {
	root := t.TempDir()
	git(t, root, "init", "-q")

	_, err := OriginRemote(root)

	if err == nil || !strings.HasPrefix(err.Error(), "read the origin remote of "+root+": ") {
		t.Fatalf("err = %v", err)
	}
}
