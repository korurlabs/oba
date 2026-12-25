package com.korur.oba.apps.mail.converter;

// 1. Framework-level
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.util.Locale;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxView;

/**
 * Reads the view of a mail list from its lower-case name in the request, the name the web app's addresses use.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
public class MailboxViewConverter implements Converter<String, MailboxView> {

    /**
     * Finds the view with this name.
     *
     * @param name the name, such as inbox
     * @return the view
     * @throws IllegalArgumentException when there is none, which answers 422
     */
    @Override
    public MailboxView convert(String name) {
        return MailboxView.valueOf(name.toUpperCase(Locale.ROOT));
    }
}
