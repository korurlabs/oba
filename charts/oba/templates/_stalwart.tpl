{{/*
"true" when Stalwart renders. People reach their mailbox only through the Mail
app and the API, so it follows both.
*/}}
{{- define "oba.stalwart.enabled" -}}
{{- if and .Values.stalwart.enabled .Values.mail.enabled .Values.api.enabled }}true{{ end }}
{{- end }}

{{/*
The Secret with the key the API manages mailboxes with, or empty. Only the setup
can fill it, because Stalwart makes the key itself.
*/}}
{{- define "oba.stalwart.accountsSecret" -}}
{{- if .Values.stalwart.accounts.domains }}
{{- printf "%s-accounts" (include "oba.componentName" (dict "root" . "name" "stalwart")) }}
{{- end }}
{{- end }}

{{/*
What Stalwart reads from its file: where its data is. Everything else is in the
data store, written by the plan below.
*/}}
{{- define "oba.stalwart.config" -}}
{{- with .Values.stalwart.postgresql }}
{{- if .host }}
{{- $password := dict "@type" "EnvironmentVariable" "variableName" "POSTGRESQL_PASSWORD" }}
{{- dict "@type" "PostgreSql" "host" .host "port" (int .port) "database" (required "stalwart.postgresql.database is empty" .database) "authUsername" (required "stalwart.postgresql.username is empty" .username) "authSecret" $password "useTls" .tls | toJson }}
{{- else }}
{{- dict "@type" "RocksDb" "path" "/var/lib/stalwart" "bufferSize" 67108864 | toJson }}
{{- end }}
{{- end }}
{{- end }}

{{/*
The variables with the secrets the settings refer to, as a list of env entries.
*/}}
{{- define "oba.stalwart.env" -}}
{{- $env := list }}
{{- with .Values.stalwart }}
{{- if .postgresql.host }}
{{- $env = append $env (list "POSTGRESQL_PASSWORD" (required "stalwart.postgresql.host needs stalwart.postgresql.existingSecret" .postgresql.existingSecret) (required "stalwart.postgresql.existingSecretPasswordKey is empty" .postgresql.existingSecretPasswordKey)) }}
{{- end }}
{{- if and (eq .blobStore.type "azure") .blobStore.existingSecret }}
{{- $env = append $env (list "AZURE_ACCOUNT_KEY" .blobStore.existingSecret "accountKey") }}
{{- else if eq .blobStore.type "s3" }}
{{- $secret := required "stalwart.blobStore.type s3 needs stalwart.blobStore.existingSecret" .blobStore.existingSecret }}
{{- $env = concat $env (list (list "S3_ACCESS_KEY_ID" $secret "accessKeyId") (list "S3_SECRET_KEY" $secret "secretKey")) }}
{{- end }}
{{- if and (eq .outgoing "relay") .relay.existingSecret }}
{{- $env = append $env (list "RELAY_PASSWORD" .relay.existingSecret "password") }}
{{- end }}
{{- end }}
{{- range $env }}
- name: {{ index . 0 }}
  valueFrom:
    secretKeyRef:
      name: {{ index . 1 }}
      key: {{ index . 2 }}
{{- end }}
{{- end }}

{{/*
What the setup and the server container share. Takes "values", "env"
and, for the one that writes the key, "kubernetes".
*/}}
{{- define "oba.stalwart.container" -}}
env:
  - name: CONFIG_PATH
    value: /etc/stalwart/config.json
  # The name of the server in its store. A pod name would add one per restart.
  - name: STALWART_HOSTNAME
    value: stalwart
  {{- with .env }}
  {{- . | nindent 2 }}
  {{- end }}
securityContext:
  {{- toYaml .values.securityContext | nindent 2 }}
volumeMounts:
  - name: data
    mountPath: /var/lib/stalwart
  - name: config
    mountPath: /etc/stalwart
    readOnly: true
  - name: tmp
    mountPath: /tmp
  {{- if .kubernetes }}
  - name: kubernetes
    mountPath: /var/run/secrets/kubernetes.io/serviceaccount
    readOnly: true
  {{- end }}
  {{- if .values.tls.existingSecret }}
  - name: tls
    mountPath: /tls
    readOnly: true
  {{- end }}
resources:
  {{- toYaml .values.resources | nindent 2 }}
{{- end }}

{{/*
The settings of the server, one step per line, for files/stalwart-setup.sh.
Stalwart merges a value into the stored one: an expression without rules needs an
empty "match", or it keeps the rules Stalwart ships with.
*/}}
{{- define "oba.stalwart.plan" -}}
{{- $ports := dict
  "smtp" (dict "name" "smtp" "protocol" "smtp" "bind" (dict "[::]:25" true) "maxConnections" 256)
  "http" (dict "name" "http" "protocol" "http" "bind" (dict "[::]:8080" true) "useTls" false) }}
{{- $manual := dict "@type" "Manual" }}
{{- with .Values.stalwart }}
{{- /* These listeners only: without any, Stalwart opens IMAP, POP3 and submission too. */}}
replace NetworkListener - - {{ $ports | toJson }}
{{- /* Other pods reach mailboxes and probes, not the management API, and never with a password. */}}
{{- $basic := dict "if" "count(split(to_lowercase(headers), 'authorization: basic')) > 1" "then" "403" }}
{{- $other := dict "if" "!contains(['jmap', 'healthz'], split(path, '/')[1])" "then" "404" }}
set Http - - {{ dict "allowedEndpoints" (dict "match" (dict "0" $basic "1" $other) "else" "200") | toJson }}
{{- /* No management web page: it would be downloaded at start, and nobody signs in to it. */}}
replace Application - - {{ dict "admin" (dict "description" "Stalwart Web Interface" "enable" false "resourceUrl" "https://github.com/stalwartlabs/webui/releases/download/v2/webui.zip" "urlPrefix" (dict "/admin" true)) | toJson }}
{{- /* Every request comes from the API, so failed sign-ins of one person must not ban its address. */}}
set Security - - {"authBanRate":null}
{{- /* Not an open relay: only a signed-in sender reaches other domains, and SMTP offers no sign-in. */}}
set MtaStageRcpt - - {"allowRelaying":{"match":{},"else":"!is_empty(authenticated_as)"}}
set MtaStageAuth - - {"saslMechanisms":{"match":{},"else":"false"}}
{{- /* Refuse forged mail when its domain asks for that. Stalwart only takes note of it by default. */}}
set SenderAuth - - {"dmarcVerify":{"match":{"0":{"if":"local_port == 25","then":"strict"}},"else":"disable"}}
{{- /*
Other servers keep the limits Stalwart ships with. Without its match, the one per domain
would let all colleagues together write to one address 25 times an hour. A signed-in person
has a limit of their own, so that a stolen account cannot send mail in bulk. Its match names
the recipient so that Stalwart counts recipients: a mail to 50 people counts 50 times. The
limit per address has no match, because one that looks at the sender would no longer hold
while a server connects.
*/}}
{{- if lt (int .recipientsPerHour) 1 }}
{{- fail "stalwart.recipientsPerHour is a number of 1 or more" }}
{{- end }}
{{- $strangers := dict "match" dict "else" "is_empty(authenticated_as)" }}
{{- $people := dict "match" dict "else" "!is_empty(authenticated_as) && !is_empty(rcpt)" }}
{{- $limits := dict
  "address" (dict "description" "Connections per address" "enable" true "key" (dict "remoteIp" true) "rate" (dict "count" 5 "period" 1000))
  "domain" (dict "description" "Mail of a domain to one recipient" "enable" true "key" (dict "senderDomain" true "rcpt" true) "match" $strangers "rate" (dict "count" 25 "period" 3600000))
  "person" (dict "description" "Recipients per signed-in sender" "enable" true "key" (dict "authenticatedAs" true) "match" $people "rate" (dict "count" (int .recipientsPerHour) "period" 3600000)) }}
replace MtaInboundThrottle - - {{ $limits | toJson }}
{{- /* When no mail leaves, refuse it while the sender still has it open, before it is queued. */}}
{{- $scripts := dict }}
{{- $script := dict "match" dict "else" "false" }}
{{- if eq .outgoing "none" }}
{{- $scripts = dict "local-only" (dict "name" "local-only" "isActive" true "contents" ($.Files.Get "files/stalwart-local-only.sieve")) }}
{{- $script = dict "match" (dict "0" (dict "if" "!is_empty(authenticated_as)" "then" "'local-only'")) "else" "false" }}
{{- end }}
replace SieveSystemScript - - {{ $scripts | toJson }}
{{- /* Messages are held in memory while they arrive. */}}
set MtaStageData - - {{ dict "maxMessageSize" (dict "match" dict "else" "36700160") "script" $script | toJson }}
{{- /* The same limit for a message a signed-in person sends or imports. */}}
set Email - - {"maxMessageSize":36700160,"maxAttachmentSize":26400000}
{{- /*
Uploads wait up to an hour for their message, and all of them count together. While one
arrives it takes three times its size in memory, outside maxBufferedMemory. So a person
sends one at a time, and the API limits those of all people.
*/}}
set Jmap - - {"maxUploadSize":36700160,"uploadQuota":314572800,"maxConcurrentUploads":1}
set SpamSettings - - {{ dict "scoreSpam" (required "stalwart.spamScore is empty" .spamScore) | toJson }}
replace Tracer - - {"console":{"@type":"Stdout","level":"info","ansi":false}}
{{- /* The defaults add up to more than the memory limit. */}}
set Cache - - {"messages":134217728,"messagesLarge":0,"groupwareLarge":0}
{{- /* An empty store would look as if everyone's mail were gone, so a new one must be named. */}}
{{- $store := default "volume" .persistence.existingClaim }}
{{- if .postgresql.host }}
{{- $store = printf "%s/%s" .postgresql.host .postgresql.database }}
{{- else if .postgresql.existingSecret }}
{{- fail "stalwart.postgresql.host is empty, but stalwart.postgresql.existingSecret is set" }}
{{- end }}
guard Domain {{ $store }} {{ default "none" .newStore }} {}
{{- $blob := dict "@type" "Default" }}
{{- $place := list "data-store" $blob }}
{{- if eq .blobStore.type "azure" }}
{{- /* Without ids or a token file, Stalwart reads those the workload identity webhook sets. */}}
{{- $auth := dict "@type" "WorkloadIdentity" }}
{{- if .blobStore.existingSecret }}
{{- $auth = dict "@type" "SharedKey" "accountKey" (dict "@type" "EnvironmentVariable" "variableName" "AZURE_ACCOUNT_KEY") }}
{{- end }}
{{- $blob = dict "@type" "Azure" "storageAccount" (required "stalwart.blobStore.type azure needs stalwart.blobStore.azure.storageAccount" .blobStore.azure.storageAccount) "container" (required "stalwart.blobStore.type azure needs stalwart.blobStore.azure.container" .blobStore.azure.container) "auth" $auth }}
{{- $place = list (printf "%s/%s" .blobStore.azure.storageAccount .blobStore.azure.container) (omit $blob "auth") }}
{{- else if eq .blobStore.type "s3" }}
{{- $id := dict "@type" "EnvironmentVariable" "variableName" "S3_ACCESS_KEY_ID" }}
{{- $key := dict "@type" "EnvironmentVariable" "variableName" "S3_SECRET_KEY" }}
{{- $region := dict "@type" "Custom" "url" (required "stalwart.blobStore.type s3 needs stalwart.blobStore.s3.url" .blobStore.s3.url) "region" .blobStore.s3.region }}
{{- $blob = dict "@type" "S3" "bucket" (required "stalwart.blobStore.type s3 needs stalwart.blobStore.s3.bucket" .blobStore.s3.bucket) "region" $region "accessKeyId" $id "secretKey" $key "sessionToken" (dict "@type" "None") }}
{{- $place = list .blobStore.s3.bucket (dict "@type" "S3" "bucket" .blobStore.s3.bucket "url" .blobStore.s3.url) }}
{{- else if .blobStore.type }}
{{- fail "stalwart.blobStore.type is empty, azure or s3" }}
{{- else if or .blobStore.existingSecret .blobStore.azure.storageAccount .blobStore.s3.bucket }}
{{- fail "stalwart.blobStore is set, but stalwart.blobStore.type is empty" }}
{{- end }}
guard BlobStore {{ index $place 0 }} {{ default "none" .newStore }} {{ index $place 1 | toJson }}
set BlobStore - - {{ $blob | toJson }}
{{- range $i, $domain := .domains }}
upsert Domain domain-{{ $i }} {{ dict "name" $domain | toJson }} {{ dict "name" $domain "certificateManagement" $manual "dnsManagement" $manual "dkimManagement" (dict "@type" "Automatic") | toJson }}
{{- end }}
{{- if and .hostname .domains }}
set SystemSettings - - {{ dict "defaultHostname" .hostname "defaultDomainId" "#domain-0" "maxBufferedMemory" 268435456 | toJson }}
{{- end }}
expire Account {{ include "oba.stalwart.accountsSecret" $ | default "-" }} {"name":"oba-accounts"} oba-accounts
{{- /*
What a person may do: mail, contacts and calendars, but no passwords or keys of their
own. At a sign-in Stalwart creates an account for any address it does not know yet,
one with a capital letter included, and has no setting against it. So when Oba manages
the mailboxes, this role lacks what opens a mailbox, and Oba grants that to each
account it creates. Any other account stays shut. It still receives: Stalwart accepts
mail for every account that exists, and would lose what the account may not take.
*/}}
{{- $open := dict "authenticate" true "emailSend" true }}
{{- $person := dict "emailReceive" true "calendarAlarmsSend" true "calendarSchedulingSend" true "calendarSchedulingReceive" true "jmapCoreEcho" true }}
{{- $all := "Get Changes Query QueryChanges Create Update Destroy" }}
{{- $some := "Get Changes Create Update Destroy" }}
{{- range $type, $verbs := dict
  "Mailbox" $all "Email" (printf "%s Copy Import Parse" $all) "Thread" "Get Changes" "SearchSnippet" "Get"
  "Identity" $some "EmailSubmission" $all "VacationResponse" "Get Create Update Destroy"
  "Blob" "Get Copy Lookup Upload" "Quota" "Get Changes Query QueryChanges" "PushSubscription" "Get Create Update Destroy"
  "AddressBook" $some "ContactCard" (printf "%s Copy Parse" $all) "Principal" "Get Changes Query QueryChanges GetAvailability"
  "Calendar" $some "CalendarEvent" (printf "%s Copy Parse" $all) "CalendarEventNotification" "Get Query" "ParticipantIdentity" $some }}
{{- range $verb := splitList " " $verbs }}
{{- $_ := set $person (printf "jmap%s%s" $type $verb) true }}
{{- end }}
{{- end }}
{{- if not .accounts.domains }}
{{- $person = merge $person $open }}
{{- end }}
upsert Role person {"description":"oba-person"} {{ dict "description" "oba-person" "enabledPermissions" $person | toJson }}
{{- if .accounts.domains }}
{{- if not .domains }}
{{- fail "stalwart.accounts.domains needs stalwart.domains" }}
{{- end }}
{{- range .accounts.domains }}
{{- if not (regexMatch "^[^:\\s,]+(:[^:\\s,]+){1,2}$" .) }}
{{- fail (printf "stalwart.accounts.domains: %q is not organizationId:emailDomain or organizationId:emailDomain:mailDomain" .) }}
{{- else if not (has (splitList ":" . | last) $.Values.stalwart.domains) }}
{{- fail (printf "stalwart.accounts.domains: the mail domain of %q is not in stalwart.domains" .) }}
{{- end }}
{{- end }}
{{- /*
Stalwart lets a key change an account only when the key holds every right of that
account. So the account has the role of a person, or it could not change people,
and one right more than its key, or the key could give its own account the name
of a person and read their new mail. The right is to test a delivery, on a path
that is closed.
*/}}
{{- $may := dict "liveDeliveryTest" true "sysDomainGet" true "sysDomainQuery" true "sysAccountGet" true "sysAccountQuery" true "sysAccountCreate" true "sysAccountUpdate" true }}
{{- $permissions := dict "@type" "Merge" "enabledPermissions" (merge $may $open) "disabledPermissions" (dict "impersonate" true "sysAccountDestroy" true) }}
upsert Account accounts {"name":"oba-accounts"} {{ dict "@type" "User" "name" "oba-accounts" "domainId" "#domain-0" "description" "Creates and blocks mailboxes for Oba" "roles" (dict "@type" "User") "permissions" $permissions | toJson }}
key ApiKey accounts {{ include "oba.stalwart.accountsSecret" $ }} {"description":"Oba","permissions":{"@type":"Disable","permissions":{"liveDeliveryTest":true}}}
{{- end }}
{{- $sign := dict "defaultUserRoleIds" (dict "#person" true) "directoryId" nil }}
{{- if .oidc.issuer }}
{{- $_ := set $sign "directoryId" "#sign-in" }}
upsert Directory sign-in {} {{ dict "@type" "Oidc" "description" "Sign-in" "issuerUrl" .oidc.issuer "claimUsername" (required "stalwart.oidc.usernameClaim is empty" .oidc.usernameClaim) "acceptedAudiences" (dict (required "stalwart.oidc.audience is empty" .oidc.audience) true) "unscopedTokens" "reject" | toJson }}
{{- end }}
set Authentication - - {{ $sign | toJson }}
{{- $certificate := dict "certificate" (dict "@type" "File" "filePath" "/tls/tls.crt") "privateKey" (dict "@type" "File" "filePath" "/tls/tls.key") }}
replace Certificate - - {{ ternary (dict "smtp" $certificate) dict (ne .tls.existingSecret "") | toJson }}
{{- /* A route name Stalwart does not know falls back to direct delivery, so it is written once. */}}
{{- $routes := dict "local" (dict "@type" "Local" "name" "local") "mx" (dict "@type" "Mx" "name" "mx") }}
{{- $tls := dict "default" (dict "name" "default") "invalid" (dict "name" "invalid-tls" "allowInvalidCerts" true) }}
{{- $route := "mx" }}
{{- $retry := dict "0" (dict "if" "retry_num > 0 && last_error == 'tls'" "then" "'invalid-tls'") }}
{{- $strategy := dict "match" $retry "else" "'default'" }}
{{- if not (has .outgoing (list "direct" "relay" "none")) }}
{{- fail "stalwart.outgoing is direct, relay or none" }}
{{- end }}
{{- if eq .outgoing "relay" }}
{{- $_ := required "stalwart.outgoing relay needs stalwart.relay.host" .relay.host }}
{{- $auth := dict "@type" "None" }}
{{- if .relay.existingSecret }}
{{- $auth = dict "@type" "Basic" "username" (required "stalwart.relay.existingSecret needs stalwart.relay.username" .relay.username) "secret" (dict "@type" "EnvironmentVariable" "variableName" "RELAY_PASSWORD") }}
{{- else if .relay.username }}
{{- fail "stalwart.relay.username needs stalwart.relay.existingSecret" }}
{{- end }}
{{- $route = "relay" }}
{{- $_ := set $routes $route (dict "@type" "Relay" "name" $route "host" .relay.host "port" (int .relay.port) "protocol" "smtp" "implicitTls" (eq (int .relay.port) 465) "auth" $auth) }}
{{- /* The relay gets a password, so its certificate must be valid at every attempt. */}}
{{- $_ := set $tls $route (dict "name" $route "startTls" "require" "dane" "disable" "mtaSts" "disable") }}
{{- $strategy = dict "match" dict "else" (squote $route) }}
{{- else if or .relay.host .relay.username .relay.existingSecret }}
{{- fail "stalwart.relay is set, but stalwart.outgoing is not relay" }}
{{- else if eq .outgoing "none" }}
{{- /* What Stalwart writes itself, such as an out-of-office answer, then fails at once instead of waiting for days. */}}
{{- $route = "local" }}
{{- end }}
replace MtaRoute - - {{ $routes | toJson }}
replace MtaTlsStrategy - - {{ $tls | toJson }}
{{- $here := dict "0" (dict "if" "is_local_domain(rcpt_domain)" "then" "'local'") }}
set MtaOutboundStrategy - - {{ dict "route" (dict "match" $here "else" (squote $route)) "tls" $strategy | toJson }}
{{- end }}
{{- end }}
