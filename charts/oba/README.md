# Oba Helm chart

Runs Oba on Kubernetes: the Spring Boot API (`api`) and the eight Next.js web apps `kazan`, `kaya`, `kalkan`, `otak`, `drive`, `chat`, `ulak` and `account`. Each component is one Deployment, one Service, one ServiceAccount and, when you enable them, one Ingress and one PodDisruptionBudget.

The chart creates no Secret, database or identity provider. You bring PostgreSQL, an OpenID Connect issuer (Oba is developed against Keycloak) and the environment of each component.

## Install

```sh
helm install oba oci://ghcr.io/korurlabs/charts/oba --version <version> -f my-values.yaml
```

The chart version, its `appVersion` and the tag of every image are the same release number. The images are `ghcr.io/korurlabs/oba-<component>:<version>`.

## Object names

Every object is named `<fullname>-<component>`, and each Service `<fullname>-<component>-service`. `<fullname>` is the release name when it contains `oba`, otherwise `<release>-oba`; set `fullnameOverride` to choose it. The pods of a component are selected by the single label `app: <fullname>-<component>`.

## Values

Every component has the same keys, under `api`, `kazan`, `kaya`, `kalkan`, `otak`, `drive`, `chat`, `ulak` and `account`:

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Render the component. |
| `replicas` | `1` | Pod count. |
| `image.repository` | `ghcr.io/korurlabs/oba-<component>` | Image. |
| `image.tag` | the chart's `appVersion` | Image tag. |
| `command`, `args` | the image's command | Container command. |
| `env` | see `values.yaml` | Plain environment entries, in the Kubernetes `env` form. Setting it replaces the default list. |
| `envFrom` | `[]` | Secrets or ConfigMaps to load as environment, for example `[{secretRef: {name: oba-api}}]`. |
| `resources` | see `values.yaml` | Requests and limits. |
| `startupProbe`, `livenessProbe`, `readinessProbe` | see `values.yaml` | Probes; `{}` turns one off. |
| `strategy` | rolling, `maxUnavailable: 0`, `maxSurge: 1` | Deployment strategy. |
| `podSecurityContext`, `securityContext` | user and group 10001, `runAsNonRoot`, read-only root filesystem, no privilege escalation, all capabilities dropped, seccomp `RuntimeDefault` | Pod and container security context. |
| `volumes`, `volumeMounts` | an emptyDir on `/tmp`; web apps also one on `/app/.next/standalone/apps/<app>/.next/cache` | Writable paths on the read-only root filesystem. Setting either replaces the default list, so keep these entries. |
| `podLabels`, `podAnnotations` | `{}` | Added to the pod template, for example for a secret-injection webhook. |
| `nodeSelector`, `tolerations`, `affinity` | empty | Scheduling. |
| `serviceAccount.create`, `serviceAccount.annotations` | `true`, `{}` | ServiceAccount. Its token for the Kubernetes API is never mounted; the workload identity webhook can still mount its Azure token. |
| `service.type`, `service.port`, `service.annotations` | `ClusterIP`, `80`, `{}` | Service. The container listens on 8080. |
| `ingress.enabled`, `className`, `annotations`, `hosts`, `tls` | off | A standard Ingress. `hosts` is a list of `{host, paths: [{path, pathType}]}`; `paths` defaults to `/` with `Prefix`. |
| `pdb.enabled`, `pdb.maxUnavailable` | `false`, `1` | PodDisruptionBudget. |

Top level: `nameOverride`, `fullnameOverride`, `imagePullSecrets` and `commonLabels`.

## Environment

### api

| Key | Required | Meaning |
|---|---|---|
| `SPRING_DATASOURCE_URL` | yes | JDBC URL of the PostgreSQL database, for example `jdbc:postgresql://postgres:5432/oba`. Flyway migrates it when the API starts. |
| `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | yes | Database credentials. |
| `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI` | yes | Issuer URL of the OpenID Connect realm whose tokens the API accepts. |
| `ENCRYPTION_SECRET` | yes | Key for the values the API encrypts at rest, for example `openssl rand -hex 32`. Keep it: a new key cannot read what the old one encrypted. |
| `AZURE_STORAGE_CONNECTION_STRING`, `AZURE_STORAGE_BLOB_BASE_URL`, `AZURE_STORAGE_CONTAINER_DEFAULT` | yes | Azure Blob Storage (or Azurite) for uploaded files. |
| `CONFIG_SIGNING_KEY`, `CONFIG_SIGNING_KEY_ID`, `CONFIG_SIGNING_KEY_VALID_FROM` | yes | The key that signs the agent configuration Kaya delivers. |
| `CONFIG_SIGNING_PREVIOUS_KEY_ID`, `CONFIG_SIGNING_PREVIOUS_PUBLIC_KEY`, `CONFIG_SIGNING_PREVIOUS_VALID_TO` | no | The previous signing key, during a key rotation. |
| `OPENAI_API_KEY`, `ANTHROPIC_API_KEY`, `GEMINI_API_KEY`, `MISTRAL_API_KEY`, `DEEPSEEK_API_KEY`, `GROK_API_KEY` | no | AI providers. |
| `AZURE_FEDERATED_TOKEN_FILE`, `AZURE_CLIENT_ID`, `AZURE_TENANT_ID` | no | Microsoft Graph, for Outlook mail, with Azure workload identity. Set by the AKS workload identity webhook, not by hand; see below. When the token file is set, the API ignores `MS_GRAPH_CLIENT_SECRET`. |
| `MS_GRAPH_CLIENT_ID`, `MS_GRAPH_CLIENT_SECRET`, `MS_GRAPH_TENANT_ID` | no | Microsoft Graph, for Outlook mail, with the app registration's client secret. For local development only; production uses workload identity. |
| `KAZAN_GITHUB_APP_ID`, `KAZAN_GITHUB_INSTALLATION_ID`, `KAZAN_GITHUB_ORGANIZATION_ID`, `KAZAN_GITHUB_PRIVATE_KEY` | no | Credentials of the GitHub App that links repositories and pull requests. |
| `KAZAN_GITHUB_WEBHOOK_SECRET` | no | The secret the GitHub App signs its webhook deliveries with, for example `openssl rand -hex 32`. Turns on `POST /kazan/integrations/github`; needs `KAZAN_GITHUB_INSTALLATION_ID` and `KAZAN_GITHUB_ORGANIZATION_ID`. |
| `KAZAN_ALERTMANAGER_ORGANIZATION_ID`, `KAZAN_ALERTMANAGER_WEBHOOK_TOKEN` | no | The Alertmanager webhook that files incident tickets, `POST /kazan/integrations/alertmanager`, for example `openssl rand -hex 32`. |
| `KAZAN_ALERTMANAGER_EXTERNAL_WEBHOOK_TOKEN`, `KAZAN_ALERTMANAGER_EXTERNAL_SYSTEM` | no | A second bearer token for the same webhook and organization, for an Alertmanager in another cluster that calls it over a public route, and the system its alerts are filed under: the API sets every alert's `system` label to it, so that sender reaches only the board its system maps to. The token must differ from `KAZAN_ALERTMANAGER_WEBHOOK_TOKEN`, so either sender can be revoked alone; it needs `KAZAN_ALERTMANAGER_ORGANIZATION_ID` and the system, or the API refuses to start. The API logs such a call as `AUTHENTICATED_EXTERNAL`. |
| `KAZAN_EXPO_ACCESS_TOKEN` | no | Push notifications to the mobile app. |
| `KAZAN_WEB_URL` | no | Public https origin of the Kazan web app, without a path, that Kazan emails link to, such as the expiration reminder's link to its ticket page. A plain value in the API `env` list of each deployment's values. Default `https://kazan.korur.com`, so a test environment without it links to production. |
| `OBA_OIDC_ISSUER_URL` | no | Public https origin of the API root, without a trailing slash, at which `/.well-known/openid-configuration` and `/.well-known/jwks.json` answer. Turns on cloud connections through workload identity federation. Permanent: every federated credential in every customer tenant names it, so changing it breaks them all. |
| `OBA_OIDC_SIGNING_KEY`, `OBA_OIDC_SIGNING_KEY_ID`, `OBA_OIDC_PUBLISHED_PUBLIC_KEY`, `OBA_OIDC_PUBLISHED_KEY_ID` | with `OBA_OIDC_ISSUER_URL` | The RSA key (PKCS#8, at least 2048 bits, base64 DER or PEM) and id that sign the assertions, for example from `openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048`. Whoever holds it can act as every connection, so keep it in a secret only the API reads. The published key (X.509 public key) and id are optional and listed in the key set during a rotation: publish the next key, sign with it at least a day later, then drop the old one. |
| `ULAK_MDM_VENDOR_CERTIFICATE`, `ULAK_MDM_VENDOR_KEY` | no | Korur's Apple MDM vendor certificate and its unencrypted private key, PEM raw or base64, from Kagi through the `oba-api` secret (`envFrom` `secretRef`). Ulak signs every organization's APNs request with them. Both empty turns APNs requests off; one alone, an unreadable value or a key of another certificate stops the API at startup with a message that names the key, never the value. |
| `ULAK_NVD_API_KEY` | no | NVD API key for the import of Mac application CVEs, from Kagi through the `oba-api` secret (`envFrom` `secretRef`). It raises NVD's rate limit from 5 to 50 requests per 30 seconds. Empty imports without a key, more slowly; a run that hits the limit stops and the next one resumes. |
| `ULAK_LOGIN_REGISTRAR_CLIENT_SECRET` | no | Secret of the Keycloak client that requests the registration token of each Mac for the Korur login, from Kagi through the `oba-api` secret (`envFrom` `secretRef`). The client's service account holds the realm role `platform-sso-registrar` and nothing else. Without it no Mac gets its login profile, and the log names this key. |
| `ULAK_LOGIN_REGISTRAR_ISSUER`, `ULAK_LOGIN_REGISTRAR_CLIENT_ID`, `ULAK_LOGIN_REGISTRAR_ORGANIZATION_IDS` | with `ULAK_LOGIN_REGISTRAR_CLIENT_SECRET` | The realm that client lives in, such as `https://auth.example.com/realms/staff` (https, no trailing slash), its client id, and the comma-separated ids of the organizations whose Macs may be registered there. The secret is only ever sent to this issuer. Plain values in the API `env` list of the deployment's values. |
| `ULAK_ACME_BASE_URL` | no | Public https origin of the API, such as `https://api.example.com`, without a path or trailing slash, at which Macs reach the Ulak device paths. A plain value in the API `env` list of the production deployment's values, not in the chart defaults and not a secret. Empty turns the device paths off; any other shape stops the API at startup. |
| `KAYA_SESSION_RETENTION_CRON` | no | Schedule of the Kaya session clean-up, default `0 30 3 * * *`. |
| `KAYA_REQUIRE_RUN_SESSION` | no | `true` refuses an agent's push allowance request that carries no session id, which an oba older than the one that sends it makes, and an agent run start from another session than the one the run's fire started, or of a run no fire named a session for (409 `KAY_AGW_044`); default `false`, which allows both and logs `Push asked without a session id`, `Agent run start from another session than the one the fire started` or `Agent run start without a fired session id`. Turn it on once every cloud VM runs the new oba and none of these warnings shows. |
| `KAYA_REVIEWER_GITHUB_TOKEN` | no | A classic personal access token with scope `public_repo` of the GitHub user that posts the reviewer agent's pull request reviews. The user needs write access to the reviewed repositories, so its approvals count. Turns on `POST /kaya/delivery/agent-reviews` together with the `KAYA_AGENT_REVIEW_*` keys. |
| `KAYA_AGENT_REVIEW_AGENT_USER_ID`, `KAYA_AGENT_REVIEW_REPOSITORIES` | no | The user id of the one agent whose machine token may post reviews through `POST /kaya/delivery/agent-reviews`, and the comma-separated `owner/name` repositories it may review. Either left empty refuses every agent review. |

The chart sets `SPRING_PROFILES_ACTIVE=prod` and `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=60.0`.

On AKS the API signs in to Microsoft Graph with Azure workload identity, so no client secret is stored. Give the app registration a federated credential for the API's ServiceAccount, annotate the ServiceAccount with `azure.workload.identity/client-id: <client id>` (`api.serviceAccount.annotations`) and label the pod with `azure.workload.identity/use: "true"` (`api.podLabels`). The webhook then mounts a projected token for the audience `api://AzureADTokenExchange` and sets `AZURE_CLIENT_ID`, `AZURE_TENANT_ID`, `AZURE_FEDERATED_TOKEN_FILE` and `AZURE_AUTHORITY_HOST`. It does so although the chart sets `automountServiceAccountToken: false`, which only turns off the default token for the Kubernetes API. The API logs at startup which credential it uses.

### Web apps

Every web app reads the same keys:

| Key | Meaning |
|---|---|
| `BASE_URL` | Public URL of this app. |
| `API_BASE_URL` | Public URL of the API. |
| `AUTH_URL` | Public origin of this app for Auth.js, usually the same as `BASE_URL`. |
| `AUTH_SECRET` | Auth.js session secret, for example `openssl rand -base64 32`. |
| `AUTH_KEYCLOAK_ISSUER` | Issuer URL of the OpenID Connect realm. |
| `AUTH_KEYCLOAK_ID`, `AUTH_KEYCLOAK_SECRET` | The OpenID Connect client of this app. |
| `KAZAN_URL`, `KAYA_URL`, `KALKAN_URL`, `OTAK_URL`, `DRIVE_URL`, `CHAT_URL`, `ULAK_URL`, `ACCOUNT_URL` | Public URLs of the other apps, for the app switcher. |

The chart sets `HOSTNAME=0.0.0.0`, so that Next.js listens on every interface of the pod.

## Example

```yaml
api:
  envFrom:
    - secretRef:
        name: oba-api
  ingress:
    enabled: true
    className: nginx
    hosts:
      - host: api.example.com
    tls:
      - secretName: api-example-com-tls
        hosts: [api.example.com]
kazan:
  envFrom:
    - secretRef:
        name: oba-kazan
  ingress:
    enabled: true
    className: nginx
    hosts:
      - host: kazan.example.com
# Turn off the apps you do not use.
otak:
  enabled: false
```

## Upgrades

The API migrates the database when it starts, and a rolling update starts the new pod before the old one stops, so for a short time the previous release runs on the new schema. Every Oba release keeps its migrations compatible with the release before it. Flyway never rolls back: to go back a release, the schema must still suit it.

The upgrade notes below name the releases that break this rule.

### Upgrade to the release after v0.48.3

This release renames the documents app from Aru to Drive, and migration `V1_2_305` renames the stored app value `ARU` to `DRIVE` in the app grants and inbox notifications. Releases v0.48.0 to v0.48.3 cannot read `DRIVE`, so during the rolling update the app list fails for every user until the old pod has stopped, which takes about a minute. Do not roll back below this release: Flyway does not undo the rename, so v0.48.x stays broken on the migrated database. If the upgrade fails, fix it forward with a newer release.

The rename also changes the chart. Take these steps before the upgrade:

- Rename the `aru:` block in your values to `drive:`. The chart reads only the component names it knows, so Helm ignores an old `aru:` block without an error, and its `enabled`, `envFrom`, `ingress` and other settings are lost: the `drive` Deployment then starts with the defaults, without your environment and without an Ingress.
- Rename `ARU_URL` to `DRIVE_URL` in the environment of every web app. When only `ARU_URL` is set, the apps fall back to `https://drive.korur.com`, and Otak answers `/documents` and `/templates` with a permanent (308) redirect to that host, which browsers cache.
- Update a custom `image.repository` (the image is now `ghcr.io/korurlabs/oba-drive`), `command` (now `["node", ".next/standalone/apps/drive/server.js"]`) or Next.js cache mount path (now `/app/.next/standalone/apps/drive/.next/cache`) that still names `aru`.
- Update anything outside the chart that points at the old object names. The Deployment, ServiceAccount and Ingress `<fullname>-aru` become `<fullname>-drive`, the Service `<fullname>-aru-service` becomes `<fullname>-drive-service`, and the PodDisruptionBudget `<fullname>-aru-pdb` becomes `<fullname>-drive-pdb`. Helm deletes the old objects on `helm upgrade`; Argo CD deletes them only when pruning is on.

The release also adds the `chat` component, which is on by default, and a Chat tile in the app switcher. CHAT notifications open the Chat app instead of Kazan, and Kazan no longer shows channels or direct messages: it sends `/chats` to `CHAT_URL` with a temporary redirect. Before the upgrade, give `chat` its environment and an Ingress, and set `CHAT_URL` in the environment of every web app: without it, the tile, the notifications and Kazan's old `/chats` addresses lead to `https://chat.korur.com`.

## License

AGPL-3.0-only. Source: https://github.com/korurlabs/oba
