package permission

import (
	"strings"
	"testing"
)

func TestRootSlug(t *testing.T) {
	if slug, err := RootSlug(" /isms/ "); err != nil || slug != "isms" {
		t.Errorf("slug %q err %v", slug, err)
	}
	if _, err := RootSlug("isms/politikalar"); err == nil ||
		!strings.Contains(err.Error(), "isms/politikalar is not a root page: grants are set on the root isms") {
		t.Errorf("err = %v", err)
	}
	if _, err := RootSlug("bad slug"); err == nil || !strings.Contains(err.Error(), "not a valid slug") {
		t.Errorf("err = %v", err)
	}
}
