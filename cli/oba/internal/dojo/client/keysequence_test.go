package client

import (
	"errors"
	"net/http"
	"testing"
)

const keyPrefixesJSON = `{"data":[{"kind":"CONTROL","prefix":"KCTL"},{"kind":"POLICY","prefix":"KPOL"}]}`

func TestListKeyPrefixes(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusOK, keyPrefixesJSON)
	prefixes, err := NewWithToken(srv.URL, "org-1", "tok").ListKeyPrefixes()
	if err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"GET", "/organizations/org-1/key-sequences", "org-1", ""})
	if len(prefixes) != 2 || prefixes[0] != (KeyPrefix{KeyKindControl, "KCTL"}) || KeyPrefixOf(prefixes, KeyKindPolicy) != "KPOL" {
		t.Errorf("prefixes = %+v", prefixes)
	}
	if KeyPrefixOf(prefixes, KeyKindRisk) != "" {
		t.Error("a missing kind has a prefix")
	}
}

func TestUpdateKeyPrefixes(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusOK, keyPrefixesJSON)
	prefixes, err := NewWithToken(srv.URL, "org-1", "tok").UpdateKeyPrefixes([]KeyPrefix{{KeyKindPolicy, "KPOL"}})
	if err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"PUT", "/organizations/org-1/key-sequences", "org-1", `{"prefixes":[{"kind":"POLICY","prefix":"KPOL"}]}`})
	if len(prefixes) != 2 {
		t.Errorf("prefixes = %+v", prefixes)
	}
}

func TestKeyPrefixCallsNeedOrganization(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusOK, `{}`)
	c := NewWithToken(srv.URL, "", "tok")
	if _, err := c.ListKeyPrefixes(); !errors.Is(err, errNoOrganization) {
		t.Errorf("ListKeyPrefixes err = %v", err)
	}
	if _, err := c.UpdateKeyPrefixes([]KeyPrefix{{KeyKindPolicy, "KPOL"}}); !errors.Is(err, errNoOrganization) {
		t.Errorf("UpdateKeyPrefixes err = %v", err)
	}
	if len(*reqs) != 0 {
		t.Errorf("requests sent: %+v", *reqs)
	}
}
