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

func TestChangeOutreachPurpose(t *testing.T) {
	srv, reqs := adminServer(t, http.StatusOK, `{"data":{"id":"o1","title":"Hi","purpose":"TEST"}}`)
	outreach, err := NewWithToken(srv.URL, "org-1", "tok").ChangeOutreachPurpose("o1", OutreachPurposeTest)
	if err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"PUT", "/otak/outreaches/o1/purpose", "org-1", `{"purpose":"TEST"}`})
	if outreach.Purpose != "TEST" {
		t.Errorf("outreach = %+v", outreach)
	}
}

func TestChangeOutreachPurposeForbidden(t *testing.T) {
	srv, _ := adminServer(t, http.StatusForbidden, `{"error":{"code":"OTK_AUT_001","message":"Admin role required."}}`)
	_, err := NewWithToken(srv.URL, "org-1", "tok").ChangeOutreachPurpose("o1", OutreachPurposeReal)
	if err == nil || ExitCode(err) == 0 {
		t.Errorf("err = %v", err)
	}
}
