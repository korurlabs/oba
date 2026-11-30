package client

import (
	"errors"
	"net/http"
	"testing"
)

const mailSendersJSON = `{"data":[` +
	`{"id":"s1","mailAddress":"jane@korur.com","type":"PERSONAL","addedBy":"u1","createdAt":"2026-11-01T10:00:00Z"},` +
	`{"id":"s2","mailAddress":"sales@korur.com","type":"SHARED","addedBy":"u1","createdAt":"2026-11-02T10:00:00Z"}]}`

func TestListMailSenders(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusOK, mailSendersJSON)
	senders, err := NewWithToken(srv.URL, "org-1", "tok").ListMailSenders()
	if err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"GET", "/otak/mail-senders", "org-1", ""})
	if len(senders) != 2 || senders[1] != (MailSender{"s2", "sales@korur.com", EmailTypeShared, "u1", "2026-11-02T10:00:00Z"}) {
		t.Errorf("senders = %+v", senders)
	}
}

func TestCreateMailSender(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusCreated, `{"data":{"id":"s1","mailAddress":"jane@korur.com","type":"PERSONAL"}}`)
	sender, err := NewWithToken(srv.URL, "org-1", "tok").CreateMailSender(NewMailSender{Type: EmailTypePersonal, MailAddress: "jane@korur.com"})
	if err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"POST", "/otak/mail-senders", "org-1", `{"type":"PERSONAL","mailAddress":"jane@korur.com"}`})
	if sender.ID != "s1" || sender.Type != EmailTypePersonal {
		t.Errorf("sender = %+v", sender)
	}
}

func TestCreateMailSenderConflict(t *testing.T) {
	srv, _ := adminServer(t, http.StatusConflict, `{"error":{"code":"OTK_STA_008","message":"mail address already added"}}`)
	_, err := NewWithToken(srv.URL, "org-1", "tok").CreateMailSender(NewMailSender{Type: EmailTypeShared, MailAddress: "sales@korur.com"})
	if ExitCode(err) != 1 || err.Error() != "OTK_STA_008: mail address already added" {
		t.Errorf("err = %v, exit %d", err, ExitCode(err))
	}
}

func TestDeleteMailSender(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusOK, `{"data":null}`)
	if err := NewWithToken(srv.URL, "org-1", "tok").DeleteMailSender("s/1"); err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"DELETE", "/otak/mail-senders/s%2F1", "org-1", ""})
}

func TestFindMailSenderByID(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusOK, mailSendersJSON)
	sender, err := NewWithToken(srv.URL, "org-1", "tok").FindMailSender("s2")
	if err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"GET", "/otak/mail-senders", "org-1", ""})
	if sender.MailAddress != "sales@korur.com" {
		t.Errorf("sender = %+v", sender)
	}
}

func TestFindMailSenderByAddressIgnoresCase(t *testing.T) {
	srv, _ := adminServer(t, http.StatusOK, mailSendersJSON)
	sender, err := NewWithToken(srv.URL, "org-1", "tok").FindMailSender(" Jane@Korur.COM ")
	if err != nil {
		t.Fatal(err)
	}
	if sender.ID != "s1" {
		t.Errorf("sender = %+v", sender)
	}
}

func TestFindMailSenderMissIsNotFound(t *testing.T) {
	srv, _ := adminServer(t, http.StatusOK, mailSendersJSON)
	_, err := NewWithToken(srv.URL, "org-1", "tok").FindMailSender("bob@korur.com")
	var apiErr *APIError
	if !errors.As(err, &apiErr) || apiErr.Status != http.StatusNotFound || apiErr.Code != CodeMailSenderNotFound {
		t.Fatalf("err = %v", err)
	}
	want := "OTK_NOT_006: no mail sender bob@korur.com in this organization; 'oba otak mail-sender list' lists them"
	if ExitCode(err) != 2 || err.Error() != want {
		t.Errorf("err = %q, exit %d", err, ExitCode(err))
	}
}

func TestFindMailSenderListFails(t *testing.T) {
	srv, _ := adminServer(t, http.StatusForbidden, `{"error":{"code":"ORG_SEC_003","message":"no access"}}`)
	_, err := NewWithToken(srv.URL, "org-1", "tok").FindMailSender("s1")
	if ExitCode(err) != 3 {
		t.Errorf("err = %v, exit %d", err, ExitCode(err))
	}
}
