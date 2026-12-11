package com.supportplatform.order;

/** What a customer can order through the bot (docs/ritarock-bot.md). */
public enum ServiceCode {
    DIRECT_POSTING("Direct posting"),
    INCAMP_REDEPLOYMENT("In-camp redeployment"),
    OUTCAMP_REDEPLOYMENT("Out-camp redeployment"),
    INCAMP_PPA_POSTING("In-camp PPA posting"),
    RELOCATION("Relocation"),
    MEDICAL_FITNESS("Medical fitness & report"),
    NERD_REGISTRATION("NERD registration");

    private final String label;

    ServiceCode(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isRedeployment() {
        return this == INCAMP_REDEPLOYMENT || this == OUTCAMP_REDEPLOYMENT;
    }
}
