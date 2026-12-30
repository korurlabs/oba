# Oba Helm chart

Runs Oba on Kubernetes: the Spring Boot API (`api`), the nine Next.js web apps `kazan`, `skills`, `kalkan`, `otak`, `drive`, `chat`, `ulak`, `account` and `mail`, LiveKit, the media server of the voice and video calls, Euro Office, the document editor, and Stalwart, the mail server. The API and each web app are one Deployment, one Service, one ServiceAccount and, when you enable them, one Ingress and one PodDisruptionBudget. LiveKit is one Deployment with two Services, Euro Office one Deployment with one Service and a volume, and Stalwart one Deployment with two Services, a ServiceAccount and a volume.

The chart creates no database or identity provider, and no Secret but the keys of the [bundled servers](#secrets-of-the-bundled-servers). You bring PostgreSQL, an OpenID Connect issuer (Oba is developed against Keycloak) and the environment of each component.

## Install

```sh
helm install oba oci://ghcr.io/korurlabs/charts/oba --version <version> -f my-values.yaml
```

The chart version, its `appVersion` and the tag of every image are the same release number. The images are `ghcr.io/korurlabs/oba-<component>:<version>`.

## Object names

Every object is named `<fullname>-<component>`, and each Service `<fullname>-<component>-service`. `<fullname>` is the release name when it contains `oba`, otherwise `<release>-oba`; set `fullnameOverride` to choose it. The pods of a component are selected by the single label `app: <fullname>-<component>`.

## Values

Every component of Oba has the same keys, under `api`, `kazan`, `skills`, `kalkan`, `otak`, `drive`, `chat`, `ulak`, `account` and `mail`:

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `true`, for `mail` `false` | Render the component. `mail` opens each user's real mailbox and needs the mail server set up first (see [Mail (Stalwart)](#mail-stalwart)), so it is off. |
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
| `ingress.enabled`, `className`, `annotations`, `hosts`, `tls` | off | A standard Ingress. `hosts` is a list of `{host, paths: [{path, pathType}]}`; `paths` defaults to `/` with `Prefix`. The Ingress of `api` also carries `/rtc` for LiveKit, and that of `drive` `/office` for Euro Office. |
| `pdb.enabled`, `pdb.maxUnavailable` | `false`, `1` | PodDisruptionBudget. |

Top level: `nameOverride`, `fullnameOverride`, `imagePullSecrets` and `commonLabels`.

## Voice and video calls (LiveKit)

The chart runs one [LiveKit](https://github.com/livekit/livekit) server (Apache-2.0, `docker.io/livekit/livekit-server`) and points the API at it: internal address, keys and webhook need nothing from you. It is on by default and renders only while `api` does. Calls work once you give two things the chart cannot know:

1. **The address browsers open calls at.** With `api.ingress` on, this is already done: the Ingress of the API also sends `/rtc` to LiveKit, and browsers use `wss://<first API host>`. Otherwise set `livekit.publicUrl` and route `/rtc` of that host to the Service `<fullname>-livekit-service`, port 7880, with WebSocket support. Do not publish its other paths. Browsers allow a microphone only on an https page, so the address is `wss://`.
2. **The public IPv4 address of the media Service**, in `livekit.media.nodeIp`. Audio and video do not pass the Ingress. Browsers send them to the Service `<fullname>-livekit-media` on UDP 7882, or on TCP 7881 where UDP is blocked, so your firewall must let both in from everywhere. After the first install, read the address with `kubectl get service <fullname>-livekit-media` and upgrade with it, or reserve a static address first and attach it through `livekit.media.service.annotations`.

The install succeeds without them. Without the first, the API refuses to start a call; without the second, people join a call but hear and see nothing from outside the cluster. The notes Helm prints say what is missing.

| Key | Default | Meaning |
|---|---|---|
| `livekit.enabled` | `true` | Render LiveKit and connect the API to it. |
| `livekit.publicUrl` | `wss://` and the first host of `api.ingress` | Address browsers open calls at. |
| `livekit.existingSecret` | empty: generated | Secret with `LIVEKIT_API_KEY` and `LIVEKIT_API_SECRET` (at least 32 bytes). |
| `livekit.media.nodeIp` | empty | Public IPv4 address of the media Service. An address, not a host name. |
| `livekit.media.useExternalIp` | `false` | Ask a public STUN server for the address instead. Right only where the pod's outbound address is also its inbound one, such as a single node. LiveKit does not start while no STUN server answers. |
| `livekit.media.udpPort`, `livekit.media.tcpPort` | `7882`, `7881` | Media ports, the same inside and outside the cluster. |
| `livekit.media.service.type` | `LoadBalancer` | See below. |
| `livekit.media.service.externalTrafficPolicy`, `livekit.media.service.annotations` | `Local`, `{}` | Media Service. |
| `livekit.image`, `resources`, `podSecurityContext`, `securityContext`, `podLabels`, `podAnnotations`, `nodeSelector`, `tolerations`, `affinity` | see `values.yaml` | As for the components. |

The type of the media Service:

- `LoadBalancer` needs a load balancer that carries UDP and TCP in one Service, which not every cloud's does, and usually costs one public address. Without one the Service stays pending: Oba runs, calls do not, and `helm --wait` runs into its timeout.
- `NodePort` suits a cluster whose nodes have public addresses. Set `udpPort` and `tcpPort` to free ports of the node port range, such as 30882 and 30881, and `nodeIp` to the address of the node that runs LiveKit.
- `ClusterIP` publishes nothing.

There is one LiveKit pod, without Redis, so a restart waits up to ten minutes for running calls. TURN is off: a caller whose network allows neither port cannot join.

To use a LiveKit server of your own, set `livekit.enabled: false` and give `api` the keys `LIVEKIT_PUBLIC_URL`, `LIVEKIT_INTERNAL_URL`, `LIVEKIT_API_KEY` and `LIVEKIT_API_SECRET`. Its webhook goes to `/kazan/integrations/livekit/webhook` of the API.

## Document editing (Euro Office)

The chart runs one [Euro Office](https://github.com/Euro-Office/DocumentServer) document server (AGPL-3.0, `ghcr.io/euro-office/documentserver`), in which Oba opens Word and Excel documents, and points the API at it: internal addresses and JWT secret need nothing from you. It is on by default and renders only while `api` does.

Browsers load the editor under `/office` on the Drive host. With `drive.ingress` on, that is already done: the Ingress of Drive also sends `/office` to the editor. Otherwise set `euroOffice.publicUrl` and route its host yourself, with WebSocket support, to the Service `<fullname>-euro-office-service`:

- `https://<host>/office`: port 8080, with the path unchanged. No prefix has to be removed.
- `https://<host>` without a path: port 80.

The editor serves only from its root, and an Ingress has no standard way to remove a path prefix, so a small nginx in the editor's pod does it. The Ingress therefore needs no rewrite annotation and no controller of a certain kind. What still depends on the controller, through `drive.ingress.annotations`:

- **ingress-nginx** refuses a request body above 1 MB, such as a pasted picture, unless you set `nginx.ingress.kubernetes.io/proxy-body-size: 100m`.
- **AWS Load Balancer Controller** reaches the `ClusterIP` Services of this chart only with `alb.ingress.kubernetes.io/target-type: ip`.
- **GKE Ingress** needs container-native load balancing for them, and closes a WebSocket after 30 seconds unless a BackendConfig raises `timeoutSec` on the editor's Service, for which the chart has no value. Use another controller there, or route the editor yourself.
- A rewrite or login annotation on Drive's Ingress also applies to `/office`; a rewrite breaks the editor.

| Key | Default | Meaning |
|---|---|---|
| `euroOffice.enabled` | `true` | Render the editor and connect the API to it. |
| `euroOffice.publicUrl` | `https://<first Drive host>/office` | Address browsers load the editor from. |
| `euroOffice.existingSecret` | empty: generated | Secret with `JWT_SECRET` (at least 32 bytes). |
| `euroOffice.persistence.size`, `euroOffice.persistence.storageClass` | `10Gi`, the cluster's default | Volume of the editor's database and working files. |
| `euroOffice.persistence.existingClaim` | empty | A claim you manage. The chart uses its folders `postgresql`, `data` and `lib`. |
| `euroOffice.resources` | 1 GiB requested, 3 GiB at most | The editor uses about 1 GB. |
| `euroOffice.image`, `podLabels`, `podAnnotations`, `nodeSelector`, `tolerations`, `affinity` | see `values.yaml` | As for the components. |

The pod starts as root, because the image runs its own PostgreSQL, Redis, RabbitMQ and nginx, each under its own user. A namespace that enforces the restricted Pod Security Standard refuses it. There is one pod and an update stops it before the new one starts, so the editor is away for a few minutes. Close open documents before you turn the editor off: Helm then deletes the volume the chart created, and with it edits that are not saved to Oba yet.

To use a Euro Office server of your own, set `euroOffice.enabled: false` and give `api` the keys `EURO_OFFICE_PUBLIC_URL`, `EURO_OFFICE_INTERNAL_URL`, `EURO_OFFICE_BACKEND_URL` (where that server reaches the API) and `EURO_OFFICE_JWT_SECRET`.

## Mail (Stalwart)

The chart runs one [Stalwart](https://stalw.art) mail server (AGPL-3.0, `docker.io/stalwartlabs/stalwart`) and gives the API its internal address. It is on by default and renders only while `mail` and `api` do, so today it is off together with `mail`. The chart configures it: there is no setup wizard, and the management pages stay closed. Four things only you can provide:

1. **Names.** `stalwart.hostname`, such as `mx.example.com`, and `stalwart.domains`, such as `[example.com]`.
2. **Sign-in.** `stalwart.oidc.issuer`, the issuer of the tokens the API forwards. A token opens the mailbox of its `email` claim when it names the audience `stalwart` and carries the scopes `urn:ietf:params:oauth:scope:mail`, `:contacts` and `:calendars`; add both to the client of the Mail app. Make sure that nobody can change their email address in the identity provider without proving that it is theirs. There are no mailbox passwords and no app passwords.
3. **DNS and port 25.** Point the hostname at the Service `<fullname>-stalwart-smtp` and the MX record of each domain at the hostname. Publish SPF (`v=spf1 mx -all`, or what your relay asks for), DMARC (`v=DMARC1; p=reject`) and DKIM records. Without `p=reject`, forged mail from your own domain is accepted. Stalwart makes the DKIM keys when it first runs: restart the Deployment once, and `kubectl logs deployment/<fullname>-stalwart -c setup` prints the records. Give the outgoing address a reverse DNS name equal to the hostname. Your firewall must let port 25 in. It must also let it out while `stalwart.outgoing` is `direct`; many clouds block that, and mail then waits for three days before its sender hears of it. Use `relay` or `none` there.
4. **A certificate** for the hostname, in a Secret of type `kubernetes.io/tls` named in `stalwart.tls.existingSecret`, for example from cert-manager. Without one, Stalwart offers a self-signed certificate: most servers still encrypt and deliver, but one that checks (MTA-STS or DANE) does not. Stalwart reads the files at start, so restart it after a renewal.

The install succeeds without them, and the notes Helm prints say what is missing.

| Key | Default | Meaning |
|---|---|---|
| `stalwart.enabled` | `true` | Render the server and point the API at it, while `mail` is on. |
| `stalwart.hostname`, `stalwart.domains` | empty | Public name, and the domains it receives mail for. The first domain is the default. |
| `stalwart.oidc.issuer`, `audience`, `usernameClaim` | empty, `stalwart`, `email` | Who signs people in. |
| `stalwart.accounts.domains` | empty | Organizations whose members get a mailbox from Oba, see below. |
| `stalwart.tls.existingSecret` | empty | Certificate for port 25. |
| `stalwart.spamScore` | `5` | Mail that scores this much or more goes to Junk. |
| `stalwart.recipientsPerHour` | `300` | How many recipients one mailbox may write to in an hour, see Limits below. |
| `stalwart.outgoing` | `direct` | How mail to other domains leaves: `direct` to their servers, through the `relay` below, or `none`. |
| `stalwart.relay.host`, `port`, `username`, `existingSecret` | empty, `587`, empty, empty | Server that takes all outgoing mail with `outgoing: relay`, with a Secret that holds `password`. Its certificate must be valid, or nothing is sent. |
| `stalwart.smtp.service.type`, `externalTrafficPolicy`, `annotations` | `LoadBalancer`, `Local`, `{}` | Service for port 25. `Local` keeps the sender's address, which the spam checks need. |
| `stalwart.persistence.size`, `storageClass`, `existingClaim` | `20Gi`, the cluster's default, empty | Volume with all mail. |
| `stalwart.postgresql.host`, `port`, `database`, `username`, `tls`, `existingSecret`, `existingSecretPasswordKey` | empty, `5432`, `stalwart`, `stalwart`, `true`, empty, `password` | A database instead of the volume, with a Secret that holds the password under the key `existingSecretPasswordKey`. The user must own the database. |
| `stalwart.newStore` | `volume` | The one data store that may start empty: `volume`, the name of your `existingClaim`, or `host/database` of PostgreSQL. |
| `stalwart.blobStore.type`, `existingSecret`, `azure.*`, `s3.*` | empty | `azure` or `s3` for message contents. The container or bucket must exist. The Secret holds `accessKeyId` and `secretKey` for S3, or `accountKey` for Azure, where workload identity works without one. |
| `stalwart.serviceAccount.annotations` | `{}` | For the ServiceAccount `<fullname>-stalwart`. |
| `stalwart.resources` | 512 MiB requested, 1 GiB at most | Stalwart sizes its caches from the limit. |
| `stalwart.image`, `podSecurityContext`, `securityContext`, `podLabels`, `podAnnotations`, `nodeSelector`, `tolerations`, `affinity` | see `values.yaml` | As for the components. |

- **Ports.** The server listens on 25 and 8080 only: no IMAP, POP3, ManageSieve or submission. Port 8080 has a `ClusterIP` Service for the API, answers only `/jmap` and the probes, and refuses passwords. Never give it an Ingress.
- **Mailboxes from Oba.** A mailbox appears at the first sign-in. For one that is there when somebody joins an organization, and is blocked when they leave, set `stalwart.accounts.domains` to entries of `organizationId:emailDomain`. Only a mailbox that Oba opened then lets anybody in: at a sign-in with any other address, Stalwart still makes an account, but a shut one. The chart also makes the account `oba-accounts` in the first domain, with a key for the API. `setup` writes the key to the Secret `<fullname>-stalwart-accounts`, the only one its ServiceAccount may read and change. Restart the API once after the first start. Never give the address to a person.
- **Opening a mailbox.** Whatever creates or opens an account must grant it `authenticate`, `emailReceive` and `emailSend` in the `enabledPermissions` of its `permissions`, of the type `Merge`. An account without `authenticate` is shut, but keeps the mail that arrives, and shows it once it is open.
- **Mail to a blocked mailbox is lost.** Stalwart accepts mail for every account that exists and looks at its rights only afterwards. It has no setting to refuse this while the sender still waits. If an account is blocked with `emailReceive` in its `disabledPermissions`, the sender gets a notice later, and none at all with `outgoing: none`. To keep that mail, block only `authenticate` and `emailSend`.
- **When there are mailboxes already.** Mailboxes from a first sign-in close when you set `stalwart.accounts.domains`, until Oba opens them. Do it at a quiet hour, in this order: set the value and upgrade, restart the API once so that it reads the key, let Oba open the mailbox of every member, and check that one of them can sign in. Mail that arrives in between is kept.
- **Small letters.** Stalwart compares the part before the @ exactly at a sign-in, so `Ann@example.com` is not the mailbox `ann@example.com`. Incoming mail reaches `ann` either way. Let the identity provider send small letters: with `stalwart.accounts.domains` another spelling is refused, and without it it opens a second, empty mailbox.
- **What a person may do.** Mail, contacts and calendars. Nobody can make a password, an app password or an API key for their own mailbox.
- **The key for mailboxes.** It may look up, create and change accounts. It cannot delete them, open their mailboxes, change its own account or give more rights than it has. Stalwart cannot limit it to blocking: whoever holds the key can also rename a mailbox, add an address to it or put it into a shared mailbox. Together with a mailbox of their own, they could so receive another person's new mail. Guard the key like an administrator's, and look for accounts whose name, addresses or groups Oba did not set.
- **A new key.** Delete the Secret, upgrade, and restart Stalwart, then the API. Every earlier key of the account ends. `setup` also makes a new key when the one in the Secret no longer works, for example after you restore a backup; its log then asks for a restart of the API. Without `stalwart.accounts.domains`, `setup` removes the account and its keys.
- **Mailboxes on another domain than the sign-in.** To try the server on `test.example.com` while people sign in as `name@example.com`, give the token a claim with the mailbox address, name it in `stalwart.oidc.usernameClaim` and use `organizationId:example.com:test.example.com`. Only administrators may set that claim's value: whoever can change it opens the mailbox it names. A token without the claim opens the mailbox of its `email`, and Stalwart has no setting against that. So nobody may change their own `email` in the identity provider either.
- **The Mail app.** Its server calls the API inside the cluster, so the chart sets its `API_BASE_URL`, and `AUTH_URL` to `https://` and the first host of `mail.ingress`. A value in `mail.env` wins, one in `mail.envFrom` does not. `mail.ingress.annotations` lets attachments through ingress-nginx unbuffered; another controller has its own setting for that.
- **No open relay.** Only a signed-in sender may write to other domains (`MtaStageRcpt.allowRelaying`), and port 25 offers no sign-in.
- **No outgoing mail.** With `outgoing: none`, mail between your own domains works. A mail with any other recipient is refused as a whole when the person sends it, with the reason. An invitation from the calendar to another domain comes back to its sender as undeliverable, and an automatic answer is dropped.
- **Settings.** Stalwart keeps its settings with the mail. An init container writes the chart's values there at every start, so they win over a change made by hand. A domain you remove from the values stays in the server. An empty `oidc.issuer` turns sign-in off.
- **Back up the volume**, or the database and the object storage together. Helm keeps the volume on uninstall and when you turn the server off. Changing `postgresql` or `blobStore` later does not move the mail there is.
- **Another store.** So that a changed value never looks like lost mail, Stalwart does not start on an empty data store that `stalwart.newStore` does not name, or on another blob store than the one with the messages. The log of `setup` says why. To begin with a new blob store anyway, name it there as `storageAccount/container`, `bucket` or `data-store`. The chart cannot tell a lost volume from a first install: set `newStore: none` once mail runs.
- **Azure without a key.** Give an identity the role Storage Blob Data Contributor on the container and a federated credential for the ServiceAccount `<fullname>-stalwart`. Then set the annotation `azure.workload.identity/client-id` in `stalwart.serviceAccount.annotations` and the label `azure.workload.identity/use: "true"` in `stalwart.podLabels`, and leave `stalwart.blobStore.existingSecret` empty.
- **Restarts.** There is one pod. A release of Oba does not restart it; a change of its own values does, and mail then waits at the sending servers. At start, `setup` waits up to five minutes for the issuer, says so in its log, then fails and starts again. While the issuer is down, a restarted pod receives no mail.
- **Limits.** A message is at most 35 MiB, received or sent, which is 25 MiB of attachments. One person can upload 300 MiB an hour for messages they are writing, one file at a time. With 1 GiB of memory, 2 uploads of 25 MiB by all people together and 1 message with such attachments being sent are safe, and each API pod keeps to that; with two API pods, as during an update, twice as much is safe too. 30 uploads at once stop the server. Messages in transit share 256 MiB, and port 25 takes 256 connections at once, 5 new ones per second from one address. Other servers may send 25 messages per hour from one domain to one person, and so may a stranger who uses your own domain as the sender. Beyond these Stalwart refuses for the moment, and the sending server tries again. It cannot limit how many connections one address keeps open.
- **Limit for people.** Mail that people send through the API does not count towards the limits for other servers. Instead, one mailbox may write to `stalwart.recipientsPerHour` recipients in a clock hour, inside and outside your domains. A mail to 50 people counts 50 times, and everybody who sends from a shared mailbox counts together. The default of 300 is a mail every 12 seconds, or 6 mails to 50 people. That is far more than a person writes, while a stolen account cannot send thousands of mails an hour. Beyond it Stalwart refuses the recipient with `452`, and the person can send again in the next hour. Raise the value if a shared mailbox writes to many people at once.
- **Forged mail.** Stalwart refuses mail that fails DMARC when the domain in `From` asks for `p=reject`. Forwarded mail passes while its DKIM signature is intact. A mailing list that changes mail from such a domain and keeps its `From` is refused, as at other large providers. A service that sends in your name needs your SPF or DKIM record.
- Port 25 inside the pod needs the sysctl `net.ipv4.ip_unprivileged_port_start`, which Kubernetes counts as safe. The pod meets the restricted Pod Security Standard.
- **Spam.** At start and every day Stalwart downloads its spam rules and network lists from GitHub. It works without them, but filters less. Mail that passes SPF, DKIM and DMARC starts near 0 and reaches the Inbox. Mail that fails them, or whose server has no reverse DNS name, gains points. If good mail ends in Junk, read the points per rule in its `X-Spam-Result` header, and raise `stalwart.spamScore` or ask the sender to fix their records.

## Secrets of the bundled servers

Without an `existingSecret`, the chart creates the Secrets `<fullname>-livekit-keys` and `<fullname>-euro-office-jwt` with random values, and `<fullname>-stalwart-accounts` empty, for Stalwart to fill. A Job, `<fullname>-create-secrets`, does this in the cluster before each install and upgrade, with the image of `kazan` and a ServiceAccount that may only create Secrets. It leaves a Secret that exists alone, so the values stay the same on every upgrade, also under Argo CD, which runs the Job before each sync. Values made while the chart renders would change there on every render.

- `helm uninstall` keeps the Secrets. Delete them yourself.
- To rotate, delete the Secret, upgrade (or sync), then restart the API and the server.
- Where the deployer may not create a Role, or a network policy keeps the Job from the Kubernetes API, create the Secrets yourself and set each `existingSecret`. Leave `stalwart.accounts.domains` empty there, because only Stalwart can make that key. The Job then does not render.

## Environment

### api

| Key | Required | Meaning |
|---|---|---|
| `SPRING_DATASOURCE_URL` | yes | JDBC URL of the PostgreSQL database, for example `jdbc:postgresql://postgres:5432/oba`. Flyway migrates it when the API starts. |
| `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | yes | Database credentials. |
| `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI` | yes | Issuer URL of the OpenID Connect realm whose tokens the API accepts. |
| `ENCRYPTION_SECRET` | yes | Key for the values the API encrypts at rest, for example `openssl rand -hex 32`. Keep it: a new key cannot read what the old one encrypted. |
| `AZURE_STORAGE_CONNECTION_STRING`, `AZURE_STORAGE_BLOB_BASE_URL`, `AZURE_STORAGE_CONTAINER_DEFAULT` | yes | Azure Blob Storage (or Azurite) for uploaded files. |
| `CONFIG_SIGNING_KEY`, `CONFIG_SIGNING_KEY_ID`, `CONFIG_SIGNING_KEY_VALID_FROM` | yes | The key that signs the agent configuration Skills delivers. |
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
| `SKILLS_SESSION_RETENTION_CRON` | no | Schedule of the Skills session clean-up, default `0 30 3 * * *`. |
| `SKILLS_REQUIRE_RUN_SESSION` | no | `true` refuses an agent's push allowance request that carries no session id, which an oba older than the one that sends it makes, and an agent run start from another session than the one the run's fire started, or of a run no fire named a session for (409 `SKL_AGW_044`); default `false`, which allows both and logs `Push asked without a session id`, `Agent run start from another session than the one the fire started` or `Agent run start without a fired session id`. Turn it on once every cloud VM runs the new oba and none of these warnings shows. |
| `SKILLS_DAILY_DUTY_RUNS_ENABLED` | no | `true` queues one run a day for every active duty of every active organization, at its start time in UTC, and each run uses a session of the agent's owner. Active duties whose start time has already passed today start within a minute after the API restarts with `true`. Moving the start time of an active duty to one that has already passed today also starts it within a minute, unless today is settled, which means that its run of today was already queued. The daily maximum of a duty counts the runs queued in a day, not the sessions fired in it. With `true`, the server also looks after each UTC day at every active duty. When the duty had no run on that day, its named person gets one notice in Updates. A failed or cancelled run counts as a run. No notice comes for a day on which the duty was stopped or paused, for a day before its first due day, for a duty of an inactive organization, or for the day the setting was turned on when the start time had already passed. A duty that was stopped and started again on the same day by its start time is still due that day, so a missing run is told. After several days without a running server only the last ended day is told. With `false` nobody is told, and the days looked at are forgotten, so turning it on again tells nothing about the time it was off. Default `false`, which starts no new run and does not stop one that is open. |
| `SKILLS_REVIEWER_GITHUB_TOKEN` | no | A classic personal access token with scope `public_repo` (`repo` for a private repository) of the GitHub user that posts the reviewer agent's pull request reviews. The user needs write access to the reviewed repositories, so its approvals count. Turns on `POST /skills/delivery/agent-reviews` together with the `SKILLS_AGENT_REVIEW_*` keys. The five minute sweep of agent runs also uses it to read the review threads and the merge state of open agent pull requests in the repositories that `SKILLS_AGENT_REVIEW_REPOSITORIES` lists as a whole, so that Oba can report an open code quality warning with a ticket comment and the failing check run `Skills code quality`, which the approvals GitHub App posts, not this token. With it the sweep also turns automatic merge off and on again for an approved pull request that stays out of the merge queue. |
| `SKILLS_AGENT_REVIEW_AGENT_USER_ID`, `SKILLS_AGENT_REVIEW_REPOSITORIES` | no | The user id of the one agent whose machine token may post reviews through `POST /skills/delivery/agent-reviews`, and the comma-separated repositories it may review, each `owner/name` or `owner/name:folder`. Either left empty refuses every agent review. |

An entry `owner/name:folder` in `SKILLS_AGENT_REVIEW_REPOSITORIES` limits the reviewer agent to one folder, and a repository can have only one such entry:

- **Outside the folder:** the agent does not review a pull request when any changed path, old or new, is not below the folder, when GitHub cuts the file list off or gives it only in part, or when it merges into another branch than the default branch. A person reviews it.
- **Behind:** the branch must hold the latest commits of the default branch. Otherwise it is behind and gets no review until the default branch is merged into it.
- **Merging and plans:** after an approval, Skills turns automatic merge on for an agent's pull request that it has cleared, but only when the rules of the default branch meet every condition for automatic merge in the next item. When they do not, or when Skills cannot read all of them, the agent still reviews, but Skills does not turn automatic merge on and a person merges. A member can still turn it on for their own pull request, and the agent's approval can then complete that merge. An approval that comes after all checks have passed can also answer `autoMerge` `FAILED`, because GitHub can refuse automatic merge for a pull request that is ready to merge. A person then merges it. The agent decides a plan only when every path of its file scope is the folder or below it, and any other plan waits for an administrator. Where automatic merge is allowed, a change whose plan the agent approved can therefore reach the default branch without a person acting on it.
- **Before you list a folder:** the files are read through the approvals GitHub App (`KAZAN_APPROVALS_GITHUB_*`), so it must be set up for the repository. Give the default branch a ruleset that the reviewer account cannot bypass, that requires an approval, that dismisses approvals on a push, and that requires the most recent push to be approved by someone other than the person who pushed it. Take queued pull requests out of a merge queue by hand, because turning automatic merge off does not do that. Automatic merge depends on the three approval settings above and also needs the following. A ruleset of the default branch must require branches to be up to date before merging, with at least one required check. Set all of these rules in rulesets, because Skills does not see classic branch protection. The default branch must have no merge queue, neither in a ruleset nor in classic branch protection, where Skills would not notice it. The repository must allow auto-merge and merge commits. Before you loosen any of these rules, turn automatic merge off on the open agent pull requests, because Skills does not read the rules again before the next approval.
- **A repository that is listed as a whole:** take it off the list, let that rollout finish, then add the entry with the folder.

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
| `KAZAN_URL`, `SKILLS_URL`, `KALKAN_URL`, `OTAK_URL`, `DRIVE_URL`, `CHAT_URL`, `MAIL_URL`, `ULAK_URL`, `ACCOUNT_URL` | Public URLs of the other apps, for the app switcher. An unset one falls back to its `korur.com` address. |
| `VAULT_URL` | Optional. Address of Vault, which the app switcher links to. Default `https://kagi.pw`. |
| `MAIL_ENABLED` | Set by the chart on every web app while `mail.enabled` is true; shows Mail in the app menu. |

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

The first release with LiveKit and Euro Office starts both in existing installs too:

- LiveKit: one pod (256 MiB of memory requested, 2 GiB at most) and a `LoadBalancer` Service, which many clouds bill.
- Euro Office: one pod that uses about 1 GB of memory (1 GiB requested, 3 GiB at most) and a 10 GiB volume.

From a release without these two servers, upgrade with `--reset-then-reuse-values` or with your values file: `helm upgrade --reuse-values` fails, because the old values have no `chat`, `mail`, `livekit`, `euroOffice` and `stalwart`.

The release that adds `mail` and Stalwart starts neither: `mail.enabled` is `false`, and Stalwart follows it.

Set `livekit.enabled: false` and `euroOffice.enabled: false` before the upgrade to keep an install as it was. Do so too if `api` already reads the `LIVEKIT_*` or `EURO_OFFICE_*` keys of another server through `envFrom`: the chart's values win over those. A key set in `api.env` wins over the chart's.

The API migrates the database when it starts, and a rolling update starts the new pod before the old one stops, so for a short time the previous release runs on the new schema. Every Oba release keeps its migrations compatible with the release before it. Flyway never rolls back: to go back a release, the schema must still suit it.

The upgrade notes below name the releases that break this rule.

### Upgrade to the release after v0.48.3

This release renames the documents app from Aru to Drive, and migration `V1_2_305` renames the stored app value `ARU` to `DRIVE` in the app grants and inbox notifications. Releases v0.48.0 to v0.48.3 cannot read `DRIVE`, so during the rolling update the app list fails for every user until the old pod has stopped, which takes about a minute. Do not roll back below this release: Flyway does not undo the rename, so v0.48.x stays broken on the migrated database. If the upgrade fails, fix it forward with a newer release.

The rename also changes the chart. Take these steps before the upgrade:

- Rename the `aru:` block in your values to `drive:`. The chart reads only the component names it knows, so Helm ignores an old `aru:` block without an error, and its `enabled`, `envFrom`, `ingress` and other settings are lost: the `drive` Deployment then starts with the defaults, without your environment and without an Ingress.
- Rename `ARU_URL` to `DRIVE_URL` in the environment of every web app. When only `ARU_URL` is set, the apps fall back to `https://drive.korur.com`, and Otak answers `/documents` and `/templates` with a permanent (308) redirect to that host, which browsers cache.
- Update a custom `image.repository` (the image is now `ghcr.io/korurlabs/oba-drive`), `command` (now `["node", ".next/standalone/apps/drive/server.js"]`) or Next.js cache mount path (now `/app/.next/standalone/apps/drive/.next/cache`) that still names `aru`.
- Update anything outside the chart that points at the old object names. The Deployment, ServiceAccount and Ingress `<fullname>-aru` become `<fullname>-drive`, the Service `<fullname>-aru-service` becomes `<fullname>-drive-service`, and the PodDisruptionBudget `<fullname>-aru-pdb` becomes `<fullname>-drive-pdb`. Helm deletes the old objects on `helm upgrade`; Argo CD deletes them only when pruning is on.

The release also adds the `chat` component, which is on by default, and a Chat tile in the app switcher. CHAT notifications open the Chat app instead of Kazan. Before the upgrade, give `chat` its environment and an Ingress, and set `CHAT_URL` in the environment of every web app: without it, the tile and the notifications lead to `https://chat.korur.com`.

### Upgrade to the release after v0.49.1

Kazan no longer shows channels or direct messages; they live in the Chat app. Kazan sends its old `/chats` addresses to `CHAT_URL` with a temporary redirect, and without that value to `https://chat.korur.com`. Before the upgrade, make sure that `chat` runs and that `CHAT_URL` is set in the environment of `kazan`.

### Upgrade to the release after v0.53.1

This release renames the agent configuration app from Kaya to Skills, with no way back and no redirect from the old name. Migration `V1_2_326` renames the database schema `kaya` to `skills`, the stored app value `KAYA` to `SKILLS` and the token kind `KAYA_MACHINE` to `SKILLS_MACHINE`. Migration `V1_2_328` revokes every machine token issued before this release, because the API now accepts only machine tokens that start with `skt_`. Older releases cannot read the renamed schema, so do not roll back below this release; fix a failed upgrade forward. The API paths move from `/kaya/...` to `/skills/...`, so an `oba` command-line tool older than this release stops working against it.

Take these steps before the upgrade:

- Rename the `kaya:` block in your values to `skills:`. Helm ignores an old `kaya:` block without an error, and the `skills` Deployment then starts with the defaults, without your environment and without an Ingress.
- Serve the app on its new host, for example `skills.korur.com`, and remove the old `kaya.korur.com` host: nothing answers on it any more. Add the new address to the redirect URIs of the app's OpenID Connect client.
- Rename `KAYA_URL` to `SKILLS_URL` in the environment of every web app. When only `KAYA_URL` is set, the apps fall back to `https://skills.korur.com`.
- Rename these keys of `api`: `KAYA_REVIEWER_GITHUB_TOKEN`, `KAYA_SESSION_RETENTION_CRON`, `KAYA_REQUIRE_RUN_SESSION`, `KAYA_DAILY_DUTY_RUNS_ENABLED`, `KAYA_AGENT_REVIEW_AGENT_USER_ID` and `KAYA_AGENT_REVIEW_REPOSITORIES` become `SKILLS_REVIEWER_GITHUB_TOKEN`, `SKILLS_SESSION_RETENTION_CRON`, `SKILLS_REQUIRE_RUN_SESSION`, `SKILLS_DAILY_DUTY_RUNS_ENABLED`, `SKILLS_AGENT_REVIEW_AGENT_USER_ID` and `SKILLS_AGENT_REVIEW_REPOSITORIES`. The API ignores the old names.
- If your secrets come from Kagi, move the web app's secrets to a Kagi app at `/oba/skills`.
- Do not move the old machine tokens: they cannot sign in after the upgrade. After it, every machine registers again with `oba skills install`, and so does the cloud key of each agent, which is a machine token whose user is the agent. Store each new token at the personal Kagi path `/skills/recorder` with the key `SKILLS_RECORDER_TOKEN`; the old path `/kaya/recorder` can be removed.
- Update a custom `image.repository` (the image is now `ghcr.io/korurlabs/oba-skills`), `command` (now `["node", ".next/standalone/apps/skills/server.js"]`) or Next.js cache mount path (now `/app/.next/standalone/apps/skills/.next/cache`) that still names `kaya`.
- Update anything outside the chart that points at the old object names: `<fullname>-kaya`, `<fullname>-kaya-service` and `<fullname>-kaya-pdb` become `<fullname>-skills`, `<fullname>-skills-service` and `<fullname>-skills-pdb`.

The session cookie of the app is renamed too, so everyone signs in to Skills once after the upgrade.

## License

AGPL-3.0-only. Source: https://github.com/korurlabs/oba

LiveKit (Apache-2.0), Euro Office (AGPL-3.0) and Stalwart (AGPL-3.0) are separate programs. The chart names their images and does not contain them.
