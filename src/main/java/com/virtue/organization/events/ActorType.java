package com.virtue.organization.events;

/**
 * Who performed the action an event records.
 *
 * <p>{@code SYSTEM} exists because operator work — provisioning, suspension —
 * has no staff actor. 001 FR-280 made the audit record's staff id nullable for
 * exactly this case.
 */
public enum ActorType {
    STAFF,
    SYSTEM
}
