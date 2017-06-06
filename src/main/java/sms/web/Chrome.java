package sms.web;

import sms.domain.Actor;
import sms.domain.Role;

/**
 * What the shared page header needs. {@code actor} and {@code username} are null when nobody is signed in;
 * {@code message} confirms the last change and is null when there is none.
 */
public record Chrome(Actor actor, String username, String csrf, String message) {
    public boolean isAdmin() {
        return actor != null && actor.role() == Role.ADMIN;
    }

    public boolean isStudent() {
        return actor != null && actor.role() == Role.STUDENT;
    }

    public boolean isInstructor() {
        return actor != null && actor.role() == Role.INSTRUCTOR;
    }
}
