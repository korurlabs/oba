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
 * tokenTarget says whether the type can be mentioned through a typed token of the form <#type:uuid> in
 * the text.
 *
 * USER belongs to no app and is a target only through a user mention of the form <@uuid>, never through
 * a <#type:uuid> token.
 */
public enum MentionEntityType {
    USER(null, false);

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
     * @return true when the type can be mentioned through a <#type:uuid> token
     */
    public boolean isTokenTarget() {
        return tokenTarget;
    }
}
