package sms.domain;

/** The signed-in user. {@code studentId} is set only for students. */
public record Actor(long userId, Role role, Long studentId) implements java.io.Serializable {
}
