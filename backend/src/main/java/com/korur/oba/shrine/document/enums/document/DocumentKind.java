package com.korur.oba.shrine.document.enums.document;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Kind of a document: HTML is a designed HTML file with its PDF, owned by a relation and issued by
 * a legal entity; FILE is one stored file of any type, with no owner, legal entity, type or
 * language.
 *
 * Bigger picture:
 * The two kinds share one table and one folder tree. The database check
 * documents_kind_fields_check keeps their fields apart, and the kind never changes after create.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
public enum DocumentKind {
    HTML,
    FILE
}
