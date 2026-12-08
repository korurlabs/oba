package client

// WithoutRateWait returns a copy of c that answers a 429 with its APIError at once, RetryAfter set,
// instead of waiting and sending the call again: for a call whose cooldown runs for minutes, such
// as a manual discovery sync, where the user is told how long to wait rather than kept waiting.
func (c *Client) WithoutRateWait() *Client {
	cp := *c
	cp.noRateWait = true
	return &cp
}
