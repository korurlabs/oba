package com.korur.oba.apps.mail.properties;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;

// 2. Third-party
import lombok.Getter;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailAccountConstant;
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;

/**
 * The mail domains of the organizations that use Mail, bound from oba.mail.accounts. Empty by default: nobody then
 * has a mailbox. The setting is checked here, because it is read before there is a validator.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Getter
@ConfigurationProperties(prefix = "oba.mail.accounts")
public class MailAccountProperties {

    // The domains of each organization.
    private Map<UUID, MailAccountDomain> domains = new LinkedHashMap<>();

    /**
     * Reads the domains. A wrong entry stops the start, so a typing error cannot silently leave an organization out.
     *
     * @param entries each an organization id and the domain of its members' addresses, and a second domain when their
     *                mailboxes are at another one than their addresses in Oba; with colons between them
     */
    public void setDomains(List<String> entries) {
        // Take every entry apart; one that is not complete is refused
        List<String[]> parts = splitEntries(entries);
        // Put the domains with their organization, which can be named once only
        Map<UUID, MailAccountDomain> read = readDomains(parts);
        // Nobody may get the mailbox of somebody else with the same name before the @
        ensureOneSource(read);
        // Only now do the domains count
        domains = read;
    }

    /**
     * Finds the domains of an organization.
     *
     * @param organizationId the organization
     * @return its domains, or empty when its members have no mailboxes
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
        // A group of companies can share one domain
        return selectOrganizations(domain);
    }

    private List<UUID> selectOrganizations(MailAccountDomain domain) {
        List<UUID> organizationIds = new ArrayList<>();
        for (Map.Entry<UUID, MailAccountDomain> entry : domains.entrySet()) {
            if (entry.getValue().equals(domain)) {
                organizationIds.add(entry.getKey());
            }
        }
        return organizationIds;
    }

    private List<String[]> splitEntries(List<String> entries) {
        List<String[]> parts = new ArrayList<>();
        // Case makes no difference in an id or a domain
        for (String entry : entries) {
            String[] entryParts = entry.toLowerCase(Locale.ROOT).split(MailAccountConstant.SEPARATOR, -1);
            // A space after a colon is easily typed and means nothing
            for (int index = 0; index < entryParts.length; index++) {
                entryParts[index] = entryParts[index].trim();
            }
            boolean isComplete = entryParts.length == 2 || entryParts.length == 3;
            // A missing or wrong domain would leave the organization without mail and nobody would know why
            if (!isComplete || !MailAccountConstant.DOMAIN.matcher(entryParts[1]).matches()
                    || !MailAccountConstant.DOMAIN.matcher(entryParts[entryParts.length - 1]).matches()) {
                throw new IllegalArgumentException(MailAccountConstant.ENTRY_INVALID.formatted(entry));
            }
            parts.add(entryParts);
        }
        return parts;
    }

    private Map<UUID, MailAccountDomain> readDomains(List<String[]> parts) {
        Map<UUID, MailAccountDomain> read = new LinkedHashMap<>();
        // The last part is the domain of the mailboxes, which is that of the addresses when there is no third
        for (String[] entryParts : parts) {
            UUID organizationId = UUID.fromString(entryParts[0]);
            // A second entry would replace the first, and its members would lose their mailboxes
            if (read.containsKey(organizationId)) {
                throw new IllegalArgumentException(
                        MailAccountConstant.ORGANIZATION_REPEATED.formatted(organizationId));
            }
            read.put(organizationId, new MailAccountDomain(entryParts[1], entryParts[entryParts.length - 1]));
        }
        return read;
    }

    private void ensureOneSource(Map<UUID, MailAccountDomain> read) {
        Map<String, String> emailDomains = new HashMap<>();
        // Two organizations may share their mailboxes when their addresses are the same too
        for (MailAccountDomain domain : read.values()) {
            String other = emailDomains.put(domain.mailDomain(), domain.emailDomain());
            // From two email domains, two people with the same name before the @ would share one mailbox
            if (other != null && !other.equals(domain.emailDomain())) {
                throw new IllegalArgumentException(
                        MailAccountConstant.MAIL_DOMAIN_SHARED.formatted(domain.mailDomain()));
            }
        }
    }
}
