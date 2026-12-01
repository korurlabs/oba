package agentrun

import (
	"context"
	"errors"
	"fmt"
	"net/http"
	"strings"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/machine"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const (
	// tokenTimeout bounds the read of the machine token, which can go through kagi. Each call has
	// the client's own bound.
	tokenTimeout = 30 * time.Second

	// codeTokenRefused is Kaya's refusal of a machine token that is missing, unknown, revoked or
	// expired, or whose machine is retired.
	codeTokenRefused = "KAY_SEC_003" // #nosec G101 -- an error code, not a credential
	// runCodePrefix starts every code of Kaya's agent work. A 409 with one of them says the run is
	// not in a state that allows the call.
	runCodePrefix = "KAY_AGW_"

	// networkSecretKind names what the network secret of a cloud environment holds for the Kaya
	// host: the machine token of the agent's machine.
	networkSecretKind = "machine token of the agent's machine"
)

// Caller sends the calls of one command. The client Connect returns is one.
type Caller interface {
	Get(path string) ([]byte, error)
	Post(path string, payload any) ([]byte, error)
}

// Connect returns the client of the run commands. They act as the agent's machine, with the
// machine token every Kaya session command sends (see machine.Token): on a laptop
// KAYA_RECORDER_TOKEN, else the one in the Kagi personal environment. The token names the
// organization and the agent, so the calls carry no organization header, and neither the sign-in
// of 'oba login' nor OBA_TOKEN is read. In a cloud run the VM holds no token: the egress proxy of
// the cloud environment adds the agent's machine token as the network secret for the Kaya host,
// so the client sends no Authorization header and follows no redirect (see client.NewProxied).
// The calls go to the host machine.APIURL chooses, over https or to this machine only.
//
// The client is the Oba client, not the Kaya one, so the run commands answer with the exit
// statuses and the --json output every other command gives, which a session's loop reads.
func Connect(ctx context.Context) (*client.Client, error) {
	apiURL := machine.APIURL()
	if err := machine.CheckTransport(apiURL); err != nil {
		return nil, err
	}
	tokenCtx, cancel := context.WithTimeout(ctx, tokenTimeout)
	defer cancel()
	token, err := machine.Token(tokenCtx)
	if err != nil {
		return nil, err
	}
	if token == machine.ProxyCredential {
		return client.NewProxied(apiURL, "", networkSecretKind)
	}
	return client.NewWithToken(apiURL, "", token).WithRefusal(machineTokenRefusal), nil
}

// machineTokenRefusal names the machine token when Kaya refuses it: the run commands send no
// other credential, so 'oba login' cannot fix the call, only a valid token of the agent's
// machine. Every other refusal is returned as it is.
func machineTokenRefusal(apiErr *client.APIError) error {
	if apiErr.Code != codeTokenRefused && apiErr.Status != http.StatusUnauthorized {
		return apiErr
	}
	return &client.APIError{
		Status: apiErr.Status,
		Code:   apiErr.Code,
		Message: fmt.Sprintf("Kaya refused the machine token: it is unknown, revoked or expired, or its machine is retired; "+
			"set the token of a machine registered for the agent in %s or in your Kagi personal environment", machine.EnvToken),
		Fields: apiErr.Fields,
	}
}

// IsConflict reports whether err is Kaya's 409 with an agent work code (KAY_AGW_...): the run is
// not in a state that allows the call, so the session stops working on it. Another 409, such as
// a concurrent update, says nothing about the run, and the call may be tried again.
func IsConflict(err error) bool {
	var apiErr *client.APIError
	return errors.As(err, &apiErr) && apiErr.Status == http.StatusConflict && strings.HasPrefix(apiErr.Code, runCodePrefix)
}
