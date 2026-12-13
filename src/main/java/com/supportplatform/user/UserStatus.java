package com.supportplatform.user;

public enum UserStatus {
    PENDING,
    ACTIVE,
    DISABLED,
    /** Off the team for good. The row stays only because messages and the audit log point to it. */
    REMOVED
}
