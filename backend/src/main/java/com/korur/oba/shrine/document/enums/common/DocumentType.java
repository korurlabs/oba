package com.korur.oba.shrine.document.enums.common;

/**
 * Kind of content a document template holds. Mapped by name to the
 * PostgreSQL enum shrine_document_type_enum, in its order, so a new constant needs a
 * migration that adds the same value to that type.
 *
 * Every type but {@link #SIGNATURE} holds the same content, an HTML file and the PDF
 * rendered from it, whose PDF is what a mail attaches. Those types differ only in meaning:
 * the label shown to the user and the list filter, so the type may change among them on
 * update. A SIGNATURE template holds a checked HTML signature and an optional PDF, so a
 * template with files never changes into or out of SIGNATURE. A mail is not a document
 * type: mails and mail templates are their own entities.
 *
 * Used by {@link com.korur.oba.shrine.document.entity.template.DocumentTemplate} and its list
 * filter.
 *
 * @see DocumentLanguage
 */
public enum DocumentType {

    /**
     * A commercial proposal.
     */
    PROPOSAL,

    /**
     * A non-disclosure agreement.
     */
    NDA,

    /**
     * General terms and conditions.
     */
    TERMS,

    /**
     * A report, such as the result of a security check.
     */
    REPORT,

    /**
     * A one-page description of a service.
     */
    SERVICE_SHEET,

    /**
     * A presentation.
     */
    PRESENTATION,

    /**
     * Any other document.
     */
    OTHER,

    /**
     * A contract, such as a service agreement.
     */
    CONTRACT,

    /**
     * A mail signature: one signature table in HTML that an outreach mail carries below its
     * body. Unlike the other types its PDF is optional, and its HTML is reduced to the
     * signature table and checked on upload. Declared last because the database type
     * received it last.
     */
    SIGNATURE
}
