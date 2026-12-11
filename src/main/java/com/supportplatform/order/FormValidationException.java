package com.supportplatform.order;

import com.supportplatform.common.error.ErrorResponse;

import java.util.List;

/** The public form was submitted with answers that need fixing; answered as 400 with one entry per field. */
public class FormValidationException extends RuntimeException {

    private final List<ErrorResponse.FieldError> fieldErrors;

    public FormValidationException(List<ErrorResponse.FieldError> fieldErrors) {
        super("Some answers need fixing.");
        this.fieldErrors = List.copyOf(fieldErrors);
    }

    public List<ErrorResponse.FieldError> getFieldErrors() {
        return fieldErrors;
    }
}
