package com.korur.oba.apps.mail.properties;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;

// 2. Third-party
import lombok.Getter;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;

/**
 * For which organizations Oba manages mail accounts, bound from oba.mail.accounts. Empty by default: Oba then
 * creates and blocks no account.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Getter
@ConfigurationProperties(prefix = "oba.mail.accounts")
public class MailAccountProperties {

    private static final String SEPARATOR = ":";

    // The domains of each organization.
    private Map<UUID, MailAccountDomain> domains = new LinkedHashMap<>();

    /**
     * Reads the domains. A wrong entry stops the start, so a typing error cannot silently leave an organization out.
     *
     * @param entries each an organization id and the domain of its members' addresses, and a second domain when their
     *                mailboxes are at another one than their addresses in Oba; with colons between them
     */
    public void setDomains(List<String> entries) {
        Map<UUID, MailAccountDomain> read = new LinkedHashMap<>();
        for (String entry : entries) {
            String[] parts = entry.trim().toLowerCase(Locale.ROOT).split(SEPARATOR, -1);
            if (parts.length < 2 || parts.length > 3 || parts[1].isBlank() || parts[parts.length - 1].isBlank()) {
                throw new IllegalArgumentException("oba.mail.accounts.domains takes organizationId:domain, or "
                        + "organizationId:emailDomain:mailDomain, not " + entry);
            }
            MailAccountDomain domain = new MailAccountDomain(parts[1], parts[parts.length - 1]);
            ensureOneSource(read, domain);
            read.put(UUID.fromString(parts[0]), domain);
        }
        domains = read;
    }

    /**
     * Finds the domains of an organization.
     *
     * @param organizationId the organization
     * @return its domains, or empty when Oba manages no accounts for it
     */
    public Optional<MailAccountDomain> findDomain(UUID organizationId) {
        return Optional.ofNullable(domains.get(organizationId));
    }

    /**
     * Lists the organizations whose members have their mailboxes at the same domain.
     *
     * @param domain the domains
     * @return their ids
     */
    public List<UUID> listOrganizations(MailAccountDomain domain) {
        List<UUID> organizationIds = new ArrayList<>();
        for (Map.Entry<UUID, MailAccountDomain> entry : domains.entrySet()) {
            if (entry.getValue().equals(domain)) {
                organizationIds.add(entry.getKey());
            }
        }
        return organizationIds;
    }

    // Two people with the same name before the @ would otherwise share one mailbox.
    private void ensureOneSource(Map<UUID, MailAccountDomain> read, MailAccountDomain domain) {
        for (MailAccountDomain other : read.values()) {
            if (other.mailDomain().equals(domain.mailDomain()) && !other.equals(domain)) {
                throw new IllegalArgumentException("oba.mail.accounts.domains gives the mailboxes of "
                        + domain.mailDomain() + " to two email domains");
            }
        }
    }
}
