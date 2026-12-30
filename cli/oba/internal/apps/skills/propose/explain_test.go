package propose

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
)

func TestExplain_aLaptopKeepsItsAdviceAndACloudRunNamesTheNetworkSecret(t *testing.T) {
	for _, tc := range []struct {
		name   string
		apiErr client.APIError
		want   string
	}{
		{
			name:   "refused token on a laptop",
			apiErr: client.APIError{Status: http.StatusUnauthorized, Code: codeTokenRefused},
			want: "Skills refused the machine token (SKILLS_RECORDER_TOKEN): it is unknown, revoked or expired, or its machine is retired.\n" +
				"Register the machine again in Skills and store the new token.",
		},
		{
			name:   "refused network secret in a cloud run",
			apiErr: client.APIError{Status: http.StatusUnauthorized, Code: codeTokenRefused, ProxyHost: "skills.example.com"},
			want: "Skills refused the network secret of this environment for skills.example.com: the machine token it holds is unknown, " +
				"revoked or expired, or its machine is retired.\nRegister the machine again in Skills and set a valid machine token as the " +
				"network secret for skills.example.com in the settings of this cloud environment.",
		},
		{
			name:   "other organization on a laptop",
			apiErr: client.APIError{Status: http.StatusForbidden, Code: codeOtherOrg, ErrorValues: map[string]any{"OrganizationId": "org-2"}},
			want: "The request named another organization (org-2) than the one your machine token belongs to, and a machine token acts " +
				"only in its own organization.\nPropose with the machine token of that organization, or register this machine in it and " +
				"store the new token.",
		},
		{
			name: "other organization in a cloud run",
			apiErr: client.APIError{Status: http.StatusForbidden, Code: codeOtherOrg, ErrorValues: map[string]any{"OrganizationId": "org-2"},
				ProxyHost: "skills.example.com"},
			want: "The request named another organization (org-2) than the one your machine token belongs to, and a machine token acts " +
				"only in its own organization.\nRegister a machine in that organization in Skills and set a valid machine token as the " +
				"network secret for skills.example.com in the settings of this cloud environment.",
		},
	} {
		t.Run(tc.name, func(t *testing.T) {
			apiErr := tc.apiErr
			got := Explain(&apiErr, 4).Error()
			if got != tc.want {
				t.Fatalf("\n got %q\nwant %q", got, tc.want)
			}
			if apiErr.ProxyHost != "" && (strings.Contains(got, "SKILLS_RECORDER_TOKEN") || strings.Contains(got, "store the new token")) {
				t.Fatalf("%q gives the advice of a laptop in a cloud run", got)
			}
		})
	}
}
