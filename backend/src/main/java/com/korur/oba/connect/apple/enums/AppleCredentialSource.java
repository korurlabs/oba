package com.korur.oba.connect.apple.enums;

/**
 * Where an Apple credential being read comes from, which decides how a refusal is answered.
 */
public enum AppleCredentialSource {

    // An administrator uploaded it just now: an unreadable value is the administrator's mistake (400).
    UPLOAD,
    // Ulak stored or generated it and read it before: an unreadable value is a server fault (500).
    STORED
}
