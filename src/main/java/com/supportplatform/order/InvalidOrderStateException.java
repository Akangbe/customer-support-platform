package com.supportplatform.order;

/** An order action that its current status does not allow; answered as 409. */
public class InvalidOrderStateException extends RuntimeException {
    public InvalidOrderStateException(String message) {
        super(message);
    }
}
