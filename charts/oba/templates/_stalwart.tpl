{{/*
"true" when Stalwart renders. People reach their mailbox only through the Mail
app and the API, so it follows both.
*/}}
{{- define "oba.stalwart.enabled" -}}
{{- if and .Values.stalwart.enabled .Values.mail.enabled .Values.api.enabled }}true{{ end }}
{{- end }}

{{/*
What Stalwart reads from its file: where its data is. Everything else is in the
data store, written by the plan below.
*/}}
{{- define "oba.stalwart.config" -}}
{{- dict "@type" "RocksDb" "path" "/var/lib/stalwart" "bufferSize" 67108864 | toJson }}
{{- end }}

{{/*
The variables with the secrets the settings refer to, as a list of env entries.
*/}}
{{- define "oba.stalwart.env" -}}
{{- $env := list }}
{{- with .Values.stalwart }}
{{- if and .relay.host .relay.existingSecret }}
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
What the setup and the server container share. Takes "values" and "env".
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
{{- /* Messages are held in memory while they arrive. */}}
set MtaStageData - - {"maxMessageSize":{"match":{},"else":"36700160"}}
replace Tracer - - {"console":{"@type":"Stdout","level":"info","ansi":false}}
{{- /* The defaults add up to more than the memory limit. */}}
set Cache - - {"messages":134217728,"messagesLarge":0,"groupwareLarge":0}
{{- range $i, $domain := .domains }}
upsert Domain domain-{{ $i }} {{ dict "name" $domain | toJson }} {{ dict "name" $domain "certificateManagement" $manual "dnsManagement" $manual "dkimManagement" (dict "@type" "Automatic") | toJson }}
{{- end }}
{{- if and .hostname .domains }}
set SystemSettings - - {{ dict "defaultHostname" .hostname "defaultDomainId" "#domain-0" "maxBufferedMemory" 268435456 | toJson }}
{{- end }}
{{- $directory := dict "directoryId" nil }}
{{- if .oidc.issuer }}
{{- $directory = dict "directoryId" "#sign-in" }}
upsert Directory sign-in {} {{ dict "@type" "Oidc" "description" "Sign-in" "issuerUrl" .oidc.issuer "claimUsername" (required "stalwart.oidc.usernameClaim is empty" .oidc.usernameClaim) "acceptedAudiences" (dict (required "stalwart.oidc.audience is empty" .oidc.audience) true) "unscopedTokens" "reject" | toJson }}
{{- end }}
set Authentication - - {{ $directory | toJson }}
{{- $certificate := dict "certificate" (dict "@type" "File" "filePath" "/tls/tls.crt") "privateKey" (dict "@type" "File" "filePath" "/tls/tls.key") }}
replace Certificate - - {{ ternary (dict "smtp" $certificate) dict (ne .tls.existingSecret "") | toJson }}
{{- /* A route name Stalwart does not know falls back to direct delivery, so it is written once. */}}
{{- $routes := dict "local" (dict "@type" "Local" "name" "local") "mx" (dict "@type" "Mx" "name" "mx") }}
{{- $tls := dict "default" (dict "name" "default") "invalid" (dict "name" "invalid-tls" "allowInvalidCerts" true) }}
{{- $route := "mx" }}
{{- $retry := dict "0" (dict "if" "retry_num > 0 && last_error == 'tls'" "then" "'invalid-tls'") }}
{{- $strategy := dict "match" $retry "else" "'default'" }}
{{- if .relay.host }}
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
{{- else if or .relay.username .relay.existingSecret }}
{{- fail "stalwart.relay.host is empty, but stalwart.relay.username or existingSecret is set" }}
{{- end }}
replace MtaRoute - - {{ $routes | toJson }}
replace MtaTlsStrategy - - {{ $tls | toJson }}
{{- $here := dict "0" (dict "if" "is_local_domain(rcpt_domain)" "then" "'local'") }}
set MtaOutboundStrategy - - {{ dict "route" (dict "match" $here "else" (squote $route)) "tls" $strategy | toJson }}
{{- end }}
{{- end }}
