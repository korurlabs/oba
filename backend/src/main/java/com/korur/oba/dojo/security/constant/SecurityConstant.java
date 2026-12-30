package com.korur.oba.dojo.security.constant;

// 1. Framework-level
import org.springframework.http.HttpMethod;

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.dojo.security.token.dto.ApiTokenEndpoint;

public class SecurityConstant {

    /**
     * The realtime STOMP endpoint. Public at the HTTP layer because a browser cannot send an
     * Authorization header on the WebSocket handshake; the handshake is authenticated instead by a
     * one-time ticket in the query string, which the client gets from an authenticated REST call
     * and which the transport redeems before it accepts the socket.
     */
    public static final String REALTIME_ENDPOINT_PATH = "/ws";

    /**
     * The OpenID Connect discovery document and key set of the issuer that signs cloud connection
     * assertions. Public because a cloud provider fetches them without credentials; they hold only
     * the issuer URL and public keys. The issuer URL is the public origin of the API root, so both
     * sit at its /.well-known.
     */
    public static final String OIDC_DISCOVERY_PATH = "/.well-known/openid-configuration";
    public static final String OIDC_JWKS_PATH = "/.well-known/jwks.json";

    // Publicly accessible paths
    public static final String[] PUBLIC_PATHS = {
        "/actuator/health/**",
        "/v3/api-docs/**",
        "/swagger-ui**",
        "/swagger-ui/**",
        "/favicon.ico",
        "/invitations/preview",
        REALTIME_ENDPOINT_PATH,
        OIDC_DISCOVERY_PATH,
        OIDC_JWKS_PATH
    };

    // Paths that need a login and an active account but no organization, so their methods carry no
    // RequiredUserAccess; the service checks any rule about the resource, such as board membership.
    // Matched as Spring path patterns against the context-relative request path.
    public static final String[] ORGANIZATION_EXEMPT_PATHS = {
        // Colleagues across every organization of the caller
        "/users",
        "/users/me/**",
        "/onboarding/**",
        // Creating an organization and listing the caller's own organizations
        "/organizations",
        // An OWNER enables a disabled organization, which the organization check would refuse;
        // the service checks the ownership
        "/organizations/*/status",
        // A phone receives the pushes of every organization of its user; the service scopes every
        // device and preference to the caller
        "/push/**",
        // An author's daily updates span organizations; the service checks any organization it is given
        "/kazan/updates/**"
    };

    // --- Alertmanager webhook chain ---
    // The webhook runs on its own chain, authenticated by a static bearer token of one organization, not a
    // JWT. The path lives under /kazan, the app whose boards the alerts become incident tickets on.
    public static final String ALERTMANAGER_WEBHOOK_PATH_PATTERN = "/kazan/integrations/alertmanager/**";
    // Granted only to a caller with the configured token, and required by the webhook chain
    public static final String AUTHORITY_INTEGRATION_ALERTMANAGER = "INTEGRATION_ALERTMANAGER";

    // --- GitHub webhook chain ---
    // The webhook runs on its own chain, authenticated by the signature GitHub computes over each
    // delivery with the App's webhook secret, not a JWT. The path lives under /kazan, the app whose
    // installation the deliveries report on.
    public static final String GITHUB_WEBHOOK_PATH_PATTERN = "/kazan/integrations/github/**";
    // Granted only to a delivery whose signature matches, and required by the webhook chain
    public static final String AUTHORITY_INTEGRATION_GITHUB = "INTEGRATION_GITHUB";
    // The signature is checked before the body is used, so the body is buffered first. GitHub caps a
    // payload at 25 MB; the events the App subscribes to are far smaller, and this bounds what an
    // unsigned caller can make the server hold.
    public static final int GITHUB_WEBHOOK_MAX_BODY_BYTES = 2 * 1024 * 1024;

    // --- Euro Office editor chain ---
    // The editor server downloads a document and posts its save callback on its own chain, authenticated by
    // the HS256 token it signs with the secret Oba shares with it, never by a user session. The path lives
    // under /documents, the library whose files the editor opens.
    public static final String EURO_OFFICE_PATH_PATTERN = "/documents/integrations/euro-office/**";
    // Granted only to a request whose editor token verifies and names the request, and required by the chain
    public static final String AUTHORITY_INTEGRATION_EURO_OFFICE = "INTEGRATION_EURO_OFFICE";
    // The name of the editor server as the principal of its requests
    public static final String EURO_OFFICE_PRINCIPAL = "euro-office";
    // The editor server wraps what it signs into this claim when the token travels in a header
    public static final String EURO_OFFICE_PAYLOAD_CLAIM = "payload";
    // The address a download token names; it must be the address of the request itself
    public static final String EURO_OFFICE_PAYLOAD_URL = "url";
    // The verified payload, stored on the request for the controller: the download's url, or the callback's
    // key, status, url and users. It is the only trusted copy of the callback.
    public static final String REQUEST_ATTRIBUTE_EURO_OFFICE_PAYLOAD = "oba.euroOfficePayload";

    // --- LiveKit webhook chain ---
    // The media server reports joins and leaves on its own chain, authenticated by the HS256 token it signs over
    // each body with the API secret Oba shares with it, not a JWT of a user. The path lives under /kazan, the app
    // whose voice channels the rooms are; the deployment points LiveKit at /kazan/integrations/livekit/webhook.
    public static final String LIVEKIT_WEBHOOK_PATH_PATTERN = "/kazan/integrations/livekit/**";
    // Granted only to a webhook whose token verifies for its body, and required by the chain
    public static final String AUTHORITY_INTEGRATION_LIVEKIT = "INTEGRATION_LIVEKIT";
    // The name of the media server as the principal of its webhooks
    public static final String LIVEKIT_PRINCIPAL = "livekit";
    // A webhook about one room and one participant is a few KiB; 64 KiB bounds what an unsigned caller can
    // make the server hold before the token is checked.
    public static final int LIVEKIT_WEBHOOK_MAX_BODY_BYTES = 64 * 1024;

    // --- Ulak ACME chains ---
    // A Mac obtains its identity certificate from the ACME server of its organization's Apple connection,
    // named by the {connectionId} segment. Two chains with disjoint, exact path lists, so their order never
    // decides which one runs: the directory and nonce reads prove nothing and read no body; every other
    // ACME request is a JWS signed by the Mac's account key.
    public static final String ULAK_ACME_DIRECTORY_PATH = "/ulak/acme/*/directory";
    public static final String ULAK_ACME_NEW_NONCE_PATH = "/ulak/acme/*/new-nonce";
    public static final String ULAK_ACME_NEW_ACCOUNT_PATH = "/ulak/acme/*/new-account";
    public static final String[] ULAK_ACME_SIGNED_PATHS = {
        ULAK_ACME_NEW_ACCOUNT_PATH,
        "/ulak/acme/*/new-order",
        "/ulak/acme/*/order/*",
        "/ulak/acme/*/authz/*",
        "/ulak/acme/*/chall/*",
        "/ulak/acme/*/finalize/*",
        "/ulak/acme/*/cert/*"
    };
    // Every ACME path, for the RequiredUserAccess check; each request still needs its own chain's authority
    public static final String ULAK_ACME_PATH_PATTERN = "/ulak/acme/**";
    // Granted to a directory or nonce request on a known connection, and required by that chain only
    public static final String AUTHORITY_INTEGRATION_ULAK_ACME_DIRECTORY = "INTEGRATION_ULAK_ACME_DIRECTORY";
    // Granted only to a request whose JWS verifies with its account key, and required by the signed chain
    public static final String AUTHORITY_INTEGRATION_ULAK_ACME = "INTEGRATION_ULAK_ACME";
    // An ACME request carries a JWK, an attestation or a CSR, all a few KiB; 64 KiB bounds what an
    // unsigned caller can make the server hold before the signature is checked.
    public static final int ULAK_ACME_MAX_BODY_BYTES = 64 * 1024;

    // --- Ulak MDM device chain ---
    // A managed Mac checks in on its own chain, authenticated by the CMS signature its identity key makes
    // over each body, never by a user. TLS ends at the proxy, so the signature is the only proof of the Mac.
    // The connection segment names the Apple connection, the only source of the organization.
    public static final String ULAK_MDM_CHECKIN_PATH = "/ulak/mdm/*/checkin";
    // The same Mac reports command results and fetches its next command here, on the same chain.
    public static final String ULAK_MDM_CONNECT_PATH = "/ulak/mdm/*/connect";
    // Granted only to a request signed by the identity of a known enrollment of the path connection
    public static final String AUTHORITY_INTEGRATION_ULAK_DEVICE = "INTEGRATION_ULAK_DEVICE";
    // The header carrying base64 of the detached CMS signature over the exact body
    public static final String ULAK_MDM_SIGNATURE_HEADER = "Mdm-Signature";
    // A check-in message is a small plist of a few KiB; 1 MiB leaves room for a large bootstrap token
    // and bounds what an unsigned caller can make the server hold before the signature is checked.
    public static final int ULAK_MDM_CHECKIN_MAX_BODY_BYTES = 1024 * 1024;
    // A connect body carries a command result; InstalledApplicationList of a Mac with many apps and a
    // ProfileList with embedded certificates are the largest, at a few hundred KiB to about 1 MiB. 4 MiB
    // leaves room for them and still bounds what an unsigned caller can make the server hold.
    public static final int ULAK_MDM_CONNECT_MAX_BODY_BYTES = 4 * 1024 * 1024;
    // A signature holds one signer certificate and one SignerInfo, about 2 KiB as base64; 16 KiB bounds the
    // parse of an unsigned caller's header.
    public static final int ULAK_MDM_SIGNATURE_MAX_CHARS = 16 * 1024;

    // --- Ulak Cloudflare posture chain ---
    // Cloudflare's custom device posture integration asks for the scores of an organization's Macs on its own
    // chain, authenticated by the token Cloudflare Access signs and forwards, never by a user. The token's
    // issuer and AUD tag name the Cloudflare connection, the only source of the organization.
    public static final String ULAK_CLOUDFLARE_POSTURE_PATH = "/ulak/cloudflare/posture";
    // Granted only to a request whose Access token verifies for a stored Cloudflare connection
    public static final String AUTHORITY_INTEGRATION_CLOUDFLARE_POSTURE = "INTEGRATION_CLOUDFLARE_POSTURE";
    // The header in which Access forwards its signed application token
    public static final String CLOUDFLARE_ACCESS_TOKEN_HEADER = "Cf-Access-Jwt-Assertion";
    // An Access token is about 1 KiB; 16 KiB bounds the parse of an unauthenticated caller's header.
    public static final int CLOUDFLARE_ACCESS_TOKEN_MAX_CHARS = 16 * 1024;

    // Paths whose own security chain authenticates the caller with a credential that is neither a JWT
    // nor an API token, and checks what it may do. Only there does the RequiredUserAccess check let such
    // an authentication through; anywhere else it is refused.
    public static final String[] INTEGRATION_CHAIN_PATHS = {
        ALERTMANAGER_WEBHOOK_PATH_PATTERN,
        GITHUB_WEBHOOK_PATH_PATTERN,
        EURO_OFFICE_PATH_PATTERN,
        LIVEKIT_WEBHOOK_PATH_PATTERN,
        ULAK_ACME_PATH_PATTERN,
        ULAK_MDM_CHECKIN_PATH,
        ULAK_MDM_CONNECT_PATH,
        ULAK_CLOUDFLARE_POSTURE_PATH
    };

    // --- API token chain ---
    public static final String AUTHORIZATION_BEARER_PREFIX = "Bearer ";

    // --- Skills machine tokens ---
    // Paths the recorder calls with a machine token to record sessions; the only machine paths open to a
    // token whose user has no Skills app
    public static final String SKILLS_MACHINE_TOKEN_INGEST_PATH = "/skills/ingest/**";
    // Paths the CLI calls with a machine token to read and change agent config; each needs the Skills app
    public static final String SKILLS_MACHINE_TOKEN_DELIVERY_PATH = "/skills/delivery/**";
    // Paths only a machine token may call; any other credential sent there is refused
    public static final List<String> SKILLS_MACHINE_TOKEN_PATHS = List.of(
            SKILLS_MACHINE_TOKEN_INGEST_PATH,
            SKILLS_MACHINE_TOKEN_DELIVERY_PATH);
    // Ingest records sessions and serves no config, so it stays open to every live token of an ACTIVE
    // machine without the membership and app checks
    public static final List<ApiTokenEndpoint> SKILLS_MACHINE_TOKEN_EXEMPT_ENDPOINTS = List.of(
            new ApiTokenEndpoint(HttpMethod.POST, SKILLS_MACHINE_TOKEN_INGEST_PATH));
    // A batch holds at most 500 events and 50 handoffs, and a delivery proposal may carry one file of
    // 5 MiB, which is about 7 MB as base64; 8 MiB bounds what one request may make the server buffer
    // before the token's user is even known to be within the rate limit.
    public static final int SKILLS_MACHINE_TOKEN_MAX_BODY_BYTES = 8 * 1024 * 1024;

    // --- Agent tokens ---
    // An agent may call every path its membership role and app grants allow, so it reserves none. The
    // only handler without RequiredUserAccess it may call is reading its own user; changing or deleting
    // that user stays a person's action.
    public static final String AGENT_TOKEN_CURRENT_USER_PATH = "/users/me";
    public static final List<ApiTokenEndpoint> AGENT_TOKEN_EXEMPT_ENDPOINTS = List.of(
            new ApiTokenEndpoint(HttpMethod.GET, AGENT_TOKEN_CURRENT_USER_PATH));
    // The Skills web API is refused to an agent token even with the Skills grant: it reads every member's
    // transcripts and changes the lessons and plan feedback delivered into people's sessions. The
    // agent's runs reach Skills with the machine token an admin registered for the agent instead.
    public static final String AGENT_TOKEN_REFUSED_SKILLS_PATH = "/skills/**";
    // Kazan's GitHub pull request reads are refused to an agent token as well. A run's session can be
    // steered by text it reads, and these reads list the titles, branches, authors and states of the pull
    // requests in every repository of the organization the GitHub App sees. No agent flow needs them.
    public static final String AGENT_TOKEN_REFUSED_KAZAN_GITHUB_PATH = "/kazan/github/**";
    // Kazan's pull request shares are refused for the same reason: a preview or a new share runs the same
    // GitHub read of a pull request in any repository of the organization, and the list and get show every
    // pull request shared in the organization. No agent flow needs them: the server itself shares the pull
    // request an agent's BUILD run links.
    public static final String AGENT_TOKEN_REFUSED_KAZAN_PULL_REQUEST_SHARES_PATH = "/kazan/pull-request-shares/**";
    // Kazan chat is refused to an agent token as well. A run's session reads ticket text and other text people
    // write, and could be steered into posting the ticket, earlier plan feedback or repository code in a channel
    // or thread every member reads. No agent flow calls it: the server posts the agent's notices, its daily
    // update card and its replies through the chat services, not this API.
    public static final String AGENT_TOKEN_REFUSED_KAZAN_CHAT_PATH = "/kazan/chat/**";
    // The same chat API on the Chat app's own path, refused for the same reason.
    public static final String AGENT_TOKEN_REFUSED_CHAT_PATH = "/chat/**";
    // Kazan's daily updates are refused for the same reason: an update is shown to every member of the
    // organization, so a steered run could post private text there. No agent flow calls them: the server
    // writes the agent's daily update card itself.
    public static final String AGENT_TOKEN_REFUSED_KAZAN_UPDATES_PATH = "/kazan/updates/**";
    // Requests one agent token may send per minute, as many as a machine token may send batches. A run
    // calls the API from the steps of its hosted session, each of which waits on the model, so two a
    // second leaves room for a burst of reads, while a run stuck in a loop or steered into flooding the
    // API is stopped within the minute instead of loading the API for every other caller.
    public static final int AGENT_TOKEN_REQUESTS_PER_MINUTE = 120;

    // Handlers of this package are guarded by the RequiredUserAccess check; framework handlers such
    // as SpringDoc and the error page are not
    public static final String OBA_PACKAGE_PREFIX = "com.korur.oba.";

    // The path variable that names the organization of a request
    public static final String PATH_VARIABLE_ORGANIZATION_ID = "organizationId";

    // --- Request attributes set once the RequiredUserAccess check passes, so one request loads its
    // user and membership once ---
    public static final String REQUEST_ATTRIBUTE_CURRENT_USER = "oba.currentUser";
    public static final String REQUEST_ATTRIBUTE_ORGANIZATION_MEMBER = "oba.organizationMember";

    // --- Sensey Security Logging Tags ---
    public static final String LOG_PREFIX = "[SenseySecurity]";
    public static final String LOG_TYPE_REQUEST = LOG_PREFIX + "[Request]";
    public static final String LOG_TYPE_CHAIN_MATCH = LOG_PREFIX + "[ChainMatch]";
    public static final String LOG_TYPE_ACCESS_DECISION = LOG_PREFIX + "[AccessDecision]";
    public static final String LOG_TYPE_JWT_VALIDATION = LOG_PREFIX + "[JwtValidation]";

    // --- Profiles ---
    public static final String PROFILE_PROD = "prod";

    // --- CORS origins of the deployed frontends, allowed in every environment ---
    // Also the origins the realtime handshake accepts, so HTTP and WebSocket clients are trusted alike.
    public static final List<String> CORS_ORIGIN_PATTERNS = List.of("https://*.sensey.io", "https://*.korur.com");

    // --- CORS request headers beyond the defaults ---
    // A client that reconnects to a server-sent event stream, such as the Skills session stream, may
    // send the id of the last event it received; the preflight must allow it or the reconnect fails.
    public static final String HEADER_LAST_EVENT_ID = "Last-Event-ID";

    // --- CORS origins of a developer's machine, off unless switched on ---
    public static final String CORS_ALLOW_LOCAL_ORIGINS_PROPERTY = "sensey.cors.allow-local-origins";
    public static final List<String> CORS_LOCAL_ORIGIN_PATTERNS = List.of(
            "http://localhost:*",
            "http://*.localhost:*");
    public static final String CORS_LOCAL_ORIGINS_IN_PROD =
            CORS_ALLOW_LOCAL_ORIGINS_PROPERTY + " is true while the " + PROFILE_PROD
                    + " profile is active; production must never allow localhost origins";
}
