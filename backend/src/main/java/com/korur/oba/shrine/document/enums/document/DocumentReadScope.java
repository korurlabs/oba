package com.korur.oba.shrine.document.enums.document;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Which documents one user may read: NONE is no document, LIBRARY is only the library of documents
 * without an owner, and EVERY_DOCUMENT is every document of the organization, relation documents
 * included.
 *
 * Bigger picture:
 * The scope follows from the user's membership, organization role and Aru app access. It is worked
 * out once per request and decides which documents a mention search or lookup may return, so a user
 * is never offered a document they could not open.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public enum DocumentReadScope {
    NONE,
    LIBRARY,
    EVERY_DOCUMENT
}
