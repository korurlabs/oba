#!/bin/sh
# Writes the chart's settings into Stalwart's data store before the server
# starts. Stalwart keeps every setting there and has no settings file, and it
# accepts changes only from an administrator. Recovery mode is the vendor's way
# in: no mail service runs, the one listener is on loopback, and the
# administrator below exists only for the seconds this script takes.
#
# The plan has one step per line: a verb, an object type, a reference, a filter
# and a JSON value.
#   set      changes the one object of a type
#   upsert   changes the object the filter finds, or creates it; later steps can
#            name it as "#reference"
#   replace  removes every object of a type and creates those of the value
#   expire   removes the account of the filter, and every key it has, unless the key
#            in the Secret named by the reference still opens it
#   key      gives the account of the step before a key, unless it has one, and
#            writes it to the Secret the filter names
#   guard    stops when the store named by the reference is a new one, unless the
#            filter names it too
set -eu

# Stalwart gives up on the issuer after half a minute and then refuses every
# sign-in until it restarts. After a node restart both start together, so wait.
issuer="$(sed -n 's/.*"issuerUrl":"\([^"]*\)".*/\1/p' "${CONFIG_PATH%/*}/plan")"
start="$(date +%s)"
while [ -n "$issuer" ] && ! curl -sSf -o /dev/null --max-time 10 "${issuer%/}/.well-known/openid-configuration"; do
  if [ "$(($(date +%s) - start))" -ge 300 ]; then
    echo "Stopped: the issuer $issuer (stalwart.oidc.issuer) did not answer, so nobody could sign in." >&2
    exit 1
  fi
  echo "Waiting for the issuer $issuer"
  sleep 5
done

port=8081
password="$(od -An -N32 -tx1 /dev/urandom | tr -d ' \n')"
created=""
new=""

STALWART_RECOVERY_MODE=1 STALWART_RECOVERY_MODE_BIND=127.0.0.1 \
  STALWART_RECOVERY_MODE_PORT="$port" STALWART_RECOVERY_ADMIN="setup:$password" \
  stalwart --config "$CONFIG_PATH" &
server=$!
trap 'kill "$server" 2>/dev/null || true' EXIT

until curl -sf -o /dev/null --max-time 10 "http://127.0.0.1:$port/healthz/live"; do
  kill -0 "$server" || { echo "Stalwart stopped before it could be set up." >&2; exit 1; }
  sleep 1
done

# Runs JMAP method calls and leaves the answer in $answer. JMAP reports a refused
# change inside a successful response, so the answer is searched for one.
call() {
  answer="$(curl -sS --fail-with-body --max-time 120 -u "setup:$password" \
    -H 'Content-Type: application/json' "http://127.0.0.1:$port/jmap/" --data-binary @- <<EOF
{"using":["urn:ietf:params:jmap:core","urn:stalwart:jmap"],"createdIds":{$created},"methodCalls":[$1]}
EOF
  )" || { echo "Stalwart refused $object: $answer" >&2; exit 1; }
  case "$answer" in
    *'"notCreated"'* | *'"notUpdated"'* | *'"notDestroyed"'* | *'["error"'*)
      echo "Stalwart refused $object: $answer" >&2
      exit 1
      ;;
  esac
}

# Reads or, with further arguments, changes a Secret of this namespace.
secret() {
  account=/var/run/secrets/kubernetes.io/serviceaccount
  url="https://$KUBERNETES_SERVICE_HOST:$KUBERNETES_SERVICE_PORT/api/v1/namespaces/$(cat "$account/namespace")/secrets/$1"
  shift
  curl -sS --fail --max-time 30 --cacert "$account/ca.crt" -H "Authorization: Bearer $(cat "$account/token")" "$@" "$url"
}

refuse() {
  echo "Stopped: $1 Undo the change of the values. If you want to start with a new store there, set stalwart.newStore to $reference." >&2
  exit 1
}

while read -r verb object reference filter value; do
  echo "Setting $object"
  [ -n "$value" ] || { echo "Stopped: the step $verb $object lacks a part. One of the values in it is empty." >&2; exit 1; }
  case "$verb" in
    set)
      call "[\"x:$object/set\",{\"update\":{\"singleton\":$value}},\"0\"]"
      ;;
    upsert)
      call "[\"x:$object/query\",{\"filter\":$filter},\"0\"]"
      id="$(printf '%s' "$answer" | sed -n 's/.*"ids":\["\([^"]*\)".*/\1/p')"
      if [ -n "$id" ]; then
        call "[\"x:$object/set\",{\"update\":{\"$id\":$value}},\"0\"]"
      else
        call "[\"x:$object/set\",{\"create\":{\"new\":$value}},\"0\"]"
        id="$(printf '%s' "$answer" | sed -n 's/.*"id":"\([^"]*\)"}}}.*/\1/p')"
      fi
      [ -n "$id" ] || { echo "Stalwart gave no id for $object $reference: $answer" >&2; exit 1; }
      created="$created${created:+,}\"$reference\":\"$id\""
      ;;
    replace)
      call "[\"x:$object/query\",{},\"0\"],[\"x:$object/set\",{\"#destroy\":{\"resultOf\":\"0\",\"name\":\"x:$object/query\",\"path\":\"/ids\"}},\"1\"],[\"x:$object/set\",{\"create\":$value},\"2\"]"
      ;;
    expire)
      if [ "$reference" != - ]; then
        held="$(secret "$reference")" || { echo "The Secret $reference could not be read." >&2; exit 1; }
        key="$(printf '%s' "$held" | tr -d ' \n' | sed -n 's/.*"api-key":"\([^"]*\)".*/\1/p' | base64 -d)"
        session="$(printf 'Authorization: Bearer %s' "$key" | curl -s --max-time 30 -w '%{http_code}' -H @- "http://127.0.0.1:$port/jmap/session")" || session=500
        case "$session" in
          *"\"username\":\"$value@"*) continue ;;
          # No verdict on the key, which may well be good.
          *429 | *5??) echo "Stalwart could not check the key in the Secret $reference: $session" >&2; exit 1 ;;
        esac
      fi
      call "[\"x:$object/query\",{\"filter\":$filter},\"0\"],[\"x:$object/set\",{\"#destroy\":{\"resultOf\":\"0\",\"name\":\"x:$object/query\",\"path\":\"/ids\"}},\"1\"]"
      ;;
    key)
      call "[\"x:$object/query\",{\"accountId\":\"$id\"},\"0\"]"
      case "$answer" in *'"ids":["'*) continue ;; esac
      call "[\"x:$object/set\",{\"accountId\":\"$id\",\"create\":{\"new\":$value}},\"0\"]"
      key="$(printf '%s' "$answer" | sed -n 's/.*"secret":"\([^"]*\)".*/\1/p')"
      [ -n "$key" ] || { echo "Stalwart gave no key." >&2; exit 1; }
      printf '{"stringData":{"api-key":"%s"}}' "$key" | secret "$filter" -X PATCH --data-binary @- \
        -H 'Content-Type: application/merge-patch+json' >/dev/null || { echo "The key is not in the Secret $filter." >&2; exit 1; }
      echo "Wrote a new key to the Secret $filter. Restart the API once, so that it reads it."
      ;;
    guard)
      if [ "$object" = Domain ]; then
        call '["x:Domain/query",{},"0"]'
        case "$answer" in *'"ids":[]'*) new=1 ;; esac
        if [ -n "$new" ] && [ "$reference" != "$filter" ]; then
          refuse "the data store $reference is empty, so all mail and settings would seem gone."
        fi
      elif [ -z "$new" ] && [ "$reference" != "$filter" ]; then
        call '["x:BlobStore/get",{"ids":["singleton"]},"0"]'
        for part in $(printf '%s' "$value" | tr -d '{}' | tr ',' ' '); do
          case "$answer" in
            *"$part"*) ;;
            *) refuse "the messages are not in the blob store $reference, so none of them would open." ;;
          esac
        done
      fi
      ;;
    *)
      echo "Unknown step: $verb" >&2
      exit 1
      ;;
  esac
done < "${CONFIG_PATH%/*}/plan"

# There is no management page to read the DKIM records on, so they go to the log.
# Stalwart makes the keys when it first runs: they show from the second start on.
object=Domain
call '["x:Domain/get",{"ids":null,"properties":["dnsZoneFile"]},"0"]'
echo "DKIM records to publish:"
printf '%s\n' "$answer" | sed 's/"dnsZoneFile":"/\n/g; s/\\n/\n/g; s/\\"/"/g' \
  | sed -n '/_domainkey.*($/,/)/p; /_domainkey.*"$/p' | grep . || echo "None yet. Restart once Stalwart has run."

trap - EXIT
kill "$server"
wait "$server"
echo "Stalwart is set up."
