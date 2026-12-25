package com.korur.oba.shrine.mention.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.access.enums.App;

/**
 * The kinds of entity that can mention another entity in their text, or be mentioned.
 *
 * app names the {@link App} the entity type belongs to, or is empty for a type that belongs to no app.
 *
 * tokenTarget says whether the type can be mentioned through a typed token of the form
 * {@code <#type:uuid>} in the text.
 *
 * USER belongs to no app and is a target only through a user mention of the form {@code <@uuid>}, never
 * through a {@code <#type:uuid>} token.
 *
 * TICKET belongs to Kazan, is a source, and is mentioned through a {@code <#ticket:uuid>} token. Its label
 * is the ticket key and title separated by one space, which stays unambiguous because a key holds no space.
 *
 * COMPLIANCE_POLICY belongs to Kazan and is mentioned through a {@code <#type:uuid>} token.
 *
 * RELATION belongs to Otak and is mentioned through a {@code <#type:uuid>} token.
 *
 * DOCUMENT belongs to Drive, the documents app, and is mentioned through a {@code <#type:uuid>} token. A
 * relation's document also needs Otak, which its provider checks.
 *
 * KALKAN_PAGE belongs to Kalkan and is mentioned through a {@code <#type:uuid>} token.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-24
 */
public enum MentionEntityType {
    USER(null, false),
    TICKET(App.KAZAN, true),
    COMPLIANCE_POLICY(App.KAZAN, true),
    RELATION(App.OTAK, true),
    DOCUMENT(App.DRIVE, true),
    KALKAN_PAGE(App.KALKAN, true);

    private final App app;
    private final boolean tokenTarget;

    MentionEntityType(App app, boolean tokenTarget) {
        this.app = app;
        this.tokenTarget = tokenTarget;
    }

    /**
     * The app the entity type belongs to.
     *
     * @return the app, or empty when the type belongs to no app
     */
    public Optional<App> findApp() {
        return Optional.ofNullable(app);
    }

    /**
     * @return true when the type can be mentioned through a {@code <#type:uuid>} token
     */
    public boolean isTokenTarget() {
        return tokenTarget;
    }
}
