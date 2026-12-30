package agentrun

import (
	"context"
	"errors"
	"fmt"
	"net/http"
	"strings"
	"time"

	skillsclient "github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const (
	// tokenTimeout bounds the read of the machine token, which can go through kagi. Each call has
	// the client's own bound.
	tokenTimeout = 30 * time.Second

	// codeTokenRefused is Skills' refusal of a machine token that is missing, unknown, revoked or
	// expired, or whose machine is retired.
	codeTokenRefused = "KAY_SEC_003" // #nosec G101 -- an error code, not a credential
	// runCodePrefix starts every code of Skills' agent work. A 409 with one of them says the run is
	// not in a state that allows the call.
	runCodePrefix = "KAY_AGW_"
)

// Connect returns the client of the run commands. They act as the agent's machine, with the
// machine token every Skills session command sends (see machine.Client): on a laptop
// SKILLS_RECORDER_TOKEN, else the one in the Kagi personal environment. The token names the
// organization and the agent, so the calls carry no organization header, and neither the sign-in
// of 'oba login' nor OBA_TOKEN is read. In a cloud run the VM holds no token: the egress proxy of
// the cloud environment adds the agent's machine token as the network secret for the Skills host,
// so the client sends no Authorization header and follows no redirect (see client.NewProxied).
func Connect(ctx context.Context) (*skillsclient.Client, error) {
	return machine.Client(ctx, tokenTimeout)
}

// refusal turns Skills' refusal of a run call into the error every other oba command returns for
// one, so the run commands print "Error: <code>: <message>" and exit 2 on a 404 and 3 on a 403
// (see client.ExitCode), which a session's loop reads. Only start-ticket exits 1 for both, as for
// every refusal: there the printed code says what the refusal concerns. A refused credential
// is named: the network secret of a cloud run, which only the environment's settings can fix, else
// the machine token, which 'oba login' cannot replace. Any other error is returned as it is.
func refusal(err error) error {
	var apiErr *skillsclient.APIError
	if !errors.As(err, &apiErr) {
		return err
	}
	refused := &client.APIError{Status: apiErr.Status, Code: apiErr.Code, Message: apiErr.Message}
	for name, value := range apiErr.ErrorValues {
		if refused.Fields == nil {
			refused.Fields = map[string]string{}
		}
		refused.Fields[name] = fmt.Sprint(value)
	}
	switch {
	case apiErr.NetworkSecretRefused():
		refused.Message = skillsclient.RefusedNetworkSecret(apiErr.ProxyHost) + "; " + skillsclient.FixNetworkSecret(apiErr.ProxyHost)
	case apiErr.Code == codeTokenRefused || apiErr.Status == http.StatusUnauthorized:
		refused.Message = fmt.Sprintf("Skills refused the machine token: it is unknown, revoked or expired, or its machine is retired; "+
			"set the token of a machine registered for the agent in %s or in your Kagi personal environment", machine.EnvToken)
	}
	return refused
}

// IsConflict reports whether err is Skills' 409 with an agent work code (KAY_AGW_...): the run is
// not in a state that allows the call, so the session stops working on it. Another 409, such as
// a concurrent update, says nothing about the run, and the call may be tried again.
func IsConflict(err error) bool {
	var apiErr *client.APIError
	return errors.As(err, &apiErr) && apiErr.Status == http.StatusConflict && strings.HasPrefix(apiErr.Code, runCodePrefix)
}
