package com.businessplatform.common;

/** A business rule that stopped an action. The message is safe to show to users. */
public class DomainException extends RuntimeException {

    public enum Kind {
        INVALID,
        UNAUTHORIZED,
        FORBIDDEN,
        NOT_FOUND,
        CONFLICT,
        UNPROCESSABLE,
        TOO_MANY_REQUESTS,
        UNAVAILABLE
    }

    private final Kind kind;
    private final String code;

    public DomainException(Kind kind, String code, String message) {
        super(message);
        this.kind = kind;
        this.code = code;
    }

    public Kind kind() {
        return kind;
    }

    public String code() {
        return code;
    }

    public static DomainException notFound() {
        return new DomainException(Kind.NOT_FOUND, "NOT_FOUND", "No encontramos lo que buscas.");
    }

    public static DomainException forbidden() {
        return new DomainException(Kind.FORBIDDEN, "FORBIDDEN", "No tienes permiso para hacer esto.");
    }
}
