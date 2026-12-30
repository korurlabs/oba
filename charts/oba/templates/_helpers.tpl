{{/*
The components, in the order they render.
*/}}
{{- define "oba.components" -}}
api kazan skills kalkan otak drive chat ulak account mail
{{- end }}

{{- define "oba.name" -}}
{{- default .Chart.Name .Values.nameOverride | trunc 63 | trimSuffix "-" }}
{{- end }}

{{/*
Prefix of every object name. Truncated so that "<fullname>-<component>-service"
stays within the 63 characters of a DNS label.
*/}}
{{- define "oba.fullname" -}}
{{- if .Values.fullnameOverride }}
{{- .Values.fullnameOverride | trunc 40 | trimSuffix "-" }}
{{- else }}
{{- $name := default .Chart.Name .Values.nameOverride }}
{{- if contains $name .Release.Name }}
{{- .Release.Name | trunc 40 | trimSuffix "-" }}
{{- else }}
{{- printf "%s-%s" .Release.Name $name | trunc 40 | trimSuffix "-" }}
{{- end }}
{{- end }}
{{- end }}

{{- define "oba.chart" -}}
{{- printf "%s-%s" .Chart.Name .Chart.Version | replace "+" "_" | trunc 63 | trimSuffix "-" }}
{{- end }}

{{/*
Name of a component's Deployment, ServiceAccount, Ingress and PDB.
Takes a dict with "root" (the top-level context) and "name" (the component).
*/}}
{{- define "oba.componentName" -}}
{{- printf "%s-%s" (include "oba.fullname" .root) .name }}
{{- end }}

{{/*
Selector of a component's pods. A Deployment selector cannot change after
creation, so this is the single "app" label and nothing else.
*/}}
{{- define "oba.selectorLabels" -}}
app: {{ include "oba.componentName" . }}
{{- end }}

{{- define "oba.labels" -}}
{{ include "oba.selectorLabels" . }}
helm.sh/chart: {{ include "oba.chart" .root }}
app.kubernetes.io/name: {{ include "oba.name" .root }}
app.kubernetes.io/instance: {{ .root.Release.Name }}
app.kubernetes.io/component: {{ .name }}
app.kubernetes.io/part-of: oba
app.kubernetes.io/version: {{ .root.Chart.AppVersion | quote }}
app.kubernetes.io/managed-by: {{ .root.Release.Service }}
{{- with .root.Values.commonLabels }}
{{ toYaml . }}
{{- end }}
{{- end }}

{{- define "oba.image" -}}
{{- $c := index .root.Values .name }}
{{- printf "%s:%s" $c.image.repository (default .root.Chart.AppVersion ($c.image.tag | toString)) }}
{{- end }}

{{/*
Address of the API inside the cluster, for the servers that call it. Without the
cluster domain, which is not cluster.local everywhere.
*/}}
{{- define "oba.apiInternalUrl" -}}
{{- $service := printf "%s-service" (include "oba.componentName" (dict "root" . "name" "api")) }}
{{- printf "http://%s.%s.svc:%v" $service .Release.Namespace .Values.api.service.port }}
{{- end }}

{{/*
First host of a component's Ingress, or empty without one. A wildcard names no
address a browser can open. Takes "root" and "name".
*/}}
{{- define "oba.ingressHost" -}}
{{- $c := index .root.Values .name }}
{{- if and $c.enabled $c.ingress.enabled $c.ingress.hosts }}
{{- $host := (first $c.ingress.hosts).host | default "" }}
{{- if not (contains "*" $host) }}{{ $host }}{{ end }}
{{- end }}
{{- end }}

{{/*
"true" when LiveKit renders. Only the API issues its tokens, so it follows the API.
*/}}
{{- define "oba.livekit.enabled" -}}
{{- if and .Values.livekit.enabled .Values.api.enabled }}true{{ end }}
{{- end }}

{{- define "oba.livekit.secretName" -}}
{{- default (printf "%s-keys" (include "oba.componentName" (dict "root" . "name" "livekit"))) .Values.livekit.existingSecret }}
{{- end }}

{{/*
Address browsers open calls at: the value, or the host of the API's Ingress,
which carries /rtc. Empty when neither is set.
*/}}
{{- define "oba.livekit.publicUrl" -}}
{{- if .Values.livekit.publicUrl }}
{{- .Values.livekit.publicUrl }}
{{- else }}
{{- with include "oba.ingressHost" (dict "root" . "name" "api") }}wss://{{ . }}{{ end }}
{{- end }}
{{- end }}

{{/*
"true" when Euro Office renders. It opens and saves documents only through the
API, so it follows the API.
*/}}
{{- define "oba.euroOffice.enabled" -}}
{{- if and .Values.euroOffice.enabled .Values.api.enabled }}true{{ end }}
{{- end }}

{{- define "oba.euroOffice.secretName" -}}
{{- default (printf "%s-jwt" (include "oba.componentName" (dict "root" . "name" "euro-office"))) .Values.euroOffice.existingSecret }}
{{- end }}

{{/*
Address browsers load the editor from: the value, or /office on the host of
Drive's Ingress. Empty when neither is set.
*/}}
{{- define "oba.euroOffice.publicUrl" -}}
{{- if .Values.euroOffice.publicUrl }}
{{- .Values.euroOffice.publicUrl }}
{{- else }}
{{- with include "oba.ingressHost" (dict "root" . "name" "drive") }}https://{{ . }}/office{{ end }}
{{- end }}
{{- end }}

{{/*
The Secrets the chart generates, as a map of name to keys.
*/}}
{{- define "oba.generatedSecrets" -}}
{{- if and (include "oba.livekit.enabled" .) (not .Values.livekit.existingSecret) }}
{{ include "oba.livekit.secretName" . }}: [LIVEKIT_API_KEY, LIVEKIT_API_SECRET]
{{- end }}
{{- if and (include "oba.euroOffice.enabled" .) (not .Values.euroOffice.existingSecret) }}
{{ include "oba.euroOffice.secretName" . }}: [JWT_SECRET]
{{- end }}
{{- if and (include "oba.stalwart.enabled" .) .Values.stalwart.accounts.domains }}
{{- /* Empty: only Stalwart can make its key. */}}
{{ include "oba.stalwart.accountsSecret" . }}: []
{{- end }}
{{- end }}

{{/*
Environment that points the API at the bundled servers. An entry api.env already
sets is left out, since a duplicate name is an error under server-side apply.
*/}}
{{- define "oba.apiServerEnv" -}}
{{- $env := list }}
{{- if include "oba.livekit.enabled" . }}
{{- $secret := include "oba.livekit.secretName" . }}
{{- range $key := list "LIVEKIT_API_KEY" "LIVEKIT_API_SECRET" }}
{{- $env = append $env (dict "name" $key "valueFrom" (dict "secretKeyRef" (dict "name" $secret "key" $key))) }}
{{- end }}
{{- $env = append $env (dict "name" "LIVEKIT_INTERNAL_URL" "value" (printf "http://%s-service.%s.svc:7880" (include "oba.componentName" (dict "root" . "name" "livekit")) .Release.Namespace)) }}
{{- with include "oba.livekit.publicUrl" . }}
{{- $env = append $env (dict "name" "LIVEKIT_PUBLIC_URL" "value" .) }}
{{- end }}
{{- end }}
{{- if include "oba.euroOffice.enabled" . }}
{{- $secret := include "oba.euroOffice.secretName" . }}
{{- $env = append $env (dict "name" "EURO_OFFICE_JWT_SECRET" "valueFrom" (dict "secretKeyRef" (dict "name" $secret "key" "JWT_SECRET"))) }}
{{- $env = append $env (dict "name" "EURO_OFFICE_INTERNAL_URL" "value" (printf "http://%s-service.%s.svc" (include "oba.componentName" (dict "root" . "name" "euro-office")) .Release.Namespace)) }}
{{- $env = append $env (dict "name" "EURO_OFFICE_BACKEND_URL" "value" (include "oba.apiInternalUrl" .)) }}
{{- with include "oba.euroOffice.publicUrl" . }}
{{- $env = append $env (dict "name" "EURO_OFFICE_PUBLIC_URL" "value" .) }}
{{- end }}
{{- end }}
{{- if include "oba.stalwart.enabled" . }}
{{- $env = append $env (dict "name" "STALWART_INTERNAL_URL" "value" (printf "http://%s-service.%s.svc:8080" (include "oba.componentName" (dict "root" . "name" "stalwart")) .Release.Namespace)) }}
{{- with include "oba.stalwart.accountsSecret" . }}
{{- $env = append $env (dict "name" "MAIL_ACCOUNT_DOMAINS" "value" (join "," $.Values.stalwart.accounts.domains)) }}
{{- /* Optional: the API starts before the mail server has made the key. */}}
{{- $env = append $env (dict "name" "STALWART_MANAGEMENT_API_KEY" "valueFrom" (dict "secretKeyRef" (dict "name" . "key" "api-key" "optional" true))) }}
{{- end }}
{{- end }}
{{- include "oba.missingEnv" (list $env .Values.api.env) }}
{{- end }}

{{/*
Environment of the Mail app, whose server is the only one that talks to the API.
AUTH_URL is compared with the origin of every request, so it follows the Ingress.
*/}}
{{- define "oba.mailServerEnv" -}}
{{- $env := list (dict "name" "API_BASE_URL" "value" (include "oba.apiInternalUrl" .)) }}
{{- with include "oba.ingressHost" (dict "root" . "name" "mail") }}
{{- $env = append $env (dict "name" "AUTH_URL" "value" (printf "https://%s" .)) }}
{{- end }}
{{- include "oba.missingEnv" (list $env .Values.mail.env) }}
{{- end }}

{{/*
Environment of every web app. MAIL_ENABLED tells the apps that this deployment
serves Mail, so they list it in the app menu and the app settings; without it
they leave Mail out. Takes "root" and "name".
*/}}
{{- define "oba.webAppEnv" -}}
{{- $env := list }}
{{- if .root.Values.mail.enabled }}
{{- $env = append $env (dict "name" "MAIL_ENABLED" "value" "true") }}
{{- end }}
{{- include "oba.missingEnv" (list $env (index .root.Values .name).env) }}
{{- end }}

{{/*
The entries of the first list whose name the second does not have.
*/}}
{{- define "oba.missingEnv" -}}
{{- $env := index . 0 }}
{{- $set := list }}
{{- range index . 1 }}{{ $set = append $set .name }}{{ end }}
{{- $missing := list }}
{{- range $env }}{{ if not (has .name $set) }}{{ $missing = append $missing . }}{{ end }}{{ end }}
{{- toYaml $missing }}
{{- end }}

{{/*
Path of a bundled server on a component's own Ingress, as path, service and port,
or empty. It shares the component's host, so it needs no further DNS name or
certificate, and it is a path of the same Ingress object because some controllers
give every Ingress a load balancer of its own. Takes "root" and "name".
*/}}
{{- define "oba.ingressServerPath" -}}
{{- if and (eq .name "api") (include "oba.livekit.enabled" .root) }}
path: /rtc
service: {{ include "oba.componentName" (dict "root" .root "name" "livekit") }}-service
port: http
{{- else if and (eq .name "drive") (include "oba.euroOffice.enabled" .root) }}
path: /office
service: {{ include "oba.componentName" (dict "root" .root "name" "euro-office") }}-service
port: office
{{- end }}
{{- end }}
