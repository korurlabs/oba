# Refuses a mail with a recipient on another domain. Nothing of it is sent, not
# even to the recipients on our own domains, so the sender knows where they stand.
# The calendar sends its own invitations and answers, and nobody would see a refusal
# of those. They pass here and come back to the sender as undeliverable.
if header :is "Auto-Submitted" "auto-generated" {
  stop;
}
let "i" "count(envelope.to)";
while "i > 0" {
  let "i" "i - 1";
  let "domain" "email_part(envelope.to[i], 'domain')";
  if eval "!is_local_domain(domain)" {
    reject "550 5.7.1 Not sent: this server only delivers mail to its own domains, and ${domain} is not one of them.";
    stop;
  }
}
