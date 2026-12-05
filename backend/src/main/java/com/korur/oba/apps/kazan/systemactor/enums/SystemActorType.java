package com.korur.oba.apps.kazan.systemactor.enums;

/**
 * Defines the kinds of system actor. Each type has exactly one system actor.
 */
public enum SystemActorType {

    // Prometheus Alertmanager, which reports firing alerts as incident tickets.
    ALERTMANAGER,

    // Oba itself, which reports what its own scheduled checks find as incident tickets.
    OBA
}
