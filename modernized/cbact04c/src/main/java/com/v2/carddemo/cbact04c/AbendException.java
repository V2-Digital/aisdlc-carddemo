package com.v2.carddemo.cbact04c;

/** Mirrors PERFORM 9999-ABEND-PROGRAM (CEE3ABD U0999). */
public final class AbendException extends RuntimeException {
    public AbendException(String message) {
        super(message);
    }
}
