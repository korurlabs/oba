package client

import (
	"net/http"
	"testing"
)

func TestSendOutreach(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusOK, `{"data":{"id":"o1","type":"MAIL","status":"SENT","sentTo":"lead@example.com","mailSenderAddress":"sales@korur.com"}}`)
	outreach, err := NewWithToken(srv.URL, "org-1", "tok").SendOutreach("o1", "s2")
	if err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"POST", "/otak/outreaches/o1/send", "org-1", `{"mailSenderId":"s2"}`})
	if outreach.Status != "SENT" || outreach.MailSenderAddress == nil || *outreach.MailSenderAddress != "sales@korur.com" {
		t.Errorf("outreach = %+v", outreach)
	}
}

func TestSendOutreachGraphDown(t *testing.T) {
	srv, _ := adminServer(t, http.StatusBadGateway, `{"error":{"code":"NTF_UPS_001","message":"mail service unavailable"}}`)
	_, err := NewWithToken(srv.URL, "org-1", "tok").SendOutreach("o1", "s2")
	if ExitCode(err) != 1 || err.Error() != "NTF_UPS_001: mail service unavailable" {
		t.Errorf("err = %v, exit %d", err, ExitCode(err))
	}
}

func TestSendOutreachTest(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusCreated, `{"data":{"id":"t1","outreachId":"o1","sentTo":"ayse@korur.com","mailSenderAddress":"sales@korur.com","attachmentNames":["a.pdf"]}}`)
	sent, err := NewWithToken(srv.URL, "org-1", "tok").SendOutreachTest("o1", "s2", "ayse@korur.com")
	if err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"POST", "/otak/outreaches/o1/test-sends", "org-1", `{"mailSenderId":"s2","recipient":"ayse@korur.com"}`})
	if sent.ID != "t1" || sent.SentTo != "ayse@korur.com" || len(sent.AttachmentNames) != 1 {
		t.Errorf("test send = %+v", sent)
	}
}

func TestListOutreachTestSends(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusOK, `{"data":[{"id":"t2"},{"id":"t1"}]}`)
	sends, err := NewWithToken(srv.URL, "org-1", "tok").ListOutreachTestSends("o1")
	if err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"GET", "/otak/outreaches/o1/test-sends", "org-1", ""})
	if len(sends) != 2 || sends[0].ID != "t2" {
		t.Errorf("test sends = %+v", sends)
	}
}

func TestConvertOutreachToTestSend(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusCreated, `{"data":{"id":"t1","outreachId":"o2","sentTo":"ayse@korur.com"}}`)
	sent, err := NewWithToken(srv.URL, "org-1", "tok").ConvertOutreachToTestSend("o1", "o2")
	if err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"POST", "/otak/outreaches/o1/test-send-conversion", "org-1", `{"targetOutreachId":"o2"}`})
	if sent.ID != "t1" || sent.OutreachID != "o2" {
		t.Errorf("test send = %+v", sent)
	}
}

func TestDeleteOutreach(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusOK, `{"message":"Outreach deleted successfully"}`)
	if err := NewWithToken(srv.URL, "org-1", "tok").DeleteOutreach("o 1"); err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"DELETE", "/otak/outreaches/o%201", "org-1", ""})
}
