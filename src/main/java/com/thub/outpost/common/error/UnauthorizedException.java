package com.thub.outpost.common.error;

import org.springframework.http.HttpStatus;

/**
 * 401: the credentials or token offered are not valid (e.g. INVALID_CREDENTIALS at login).
 * Keep the message generic: it must not reveal which part was wrong (for example, whether an email exists).
 */
public class UnauthorizedException extends ApiException {

    public UnauthorizedException(String code, String message) {
        super(HttpStatus.UNAUTHORIZED, code, message);
    }
}
