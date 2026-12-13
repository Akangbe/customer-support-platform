package com.supportplatform.order;

import com.supportplatform.order.NerdFormDefinition.FieldDef;
import com.supportplatform.order.NerdFormDefinition.Type;

import java.util.List;

/**
 * What RitaRock needs for an NYSC order. The server sends these fields to
 * the form page, so unlike the NERD form they are defined only here (the
 * frontend's test-data mode has a copy, src/mocks/nysc-form.ts).
 */
public final class NyscFormDefinition {

    /** Kept apart from the other answers: see {@link OrderService#revealPortalPassword}. */
    public static final String PORTAL_PASSWORD = "portalPassword";
    public static final String PREFERRED_STATE = "preferredState";

    /** The two options of the posting services, as they stand in the price table. */
    public static final String LAGOS_ABUJA = "Lagos or Abuja";
    public static final String OTHER_STATES = "Other states";

    public static final String DETAILS = "Your details";
    private static final String PORTAL = "NYSC portal login";

    private NyscFormDefinition() {
    }

    public static List<FieldDef> fieldsFor(CustomerOrder order) {
        // Before camp a corps member has a call-up number; from camp on, a state code.
        // TODO(RitaRock): no form was given for PPA posting. Those customers are in camp, so they get the state code one.
        FieldDef number = order.getService() == ServiceCode.DIRECT_POSTING
                ? text("callUpNumber", "Call-up number")
                : text("stateCode", "State code");
        return List.of(
                text("fullName", "Full name"),
                number,
                text("course", "Course"),
                new FieldDef("stateOfOrigin", "State of origin", DETAILS, Type.SELECT, NerdFormDefinition.NIGERIAN_STATES),
                new FieldDef(PREFERRED_STATE, "Preferred state", DETAILS, Type.SELECT, preferredStates(order.getOption())),
                new FieldDef("portalEmail", "Email", PORTAL, Type.EMAIL, List.of()),
                new FieldDef(PORTAL_PASSWORD, "Password", PORTAL, Type.PASSWORD, List.of()));
    }

    /** Only the states the quoted price covers: the form must not turn an "Other states" order into a Lagos one. */
    static List<String> preferredStates(String option) {
        List<String> all = NerdFormDefinition.NIGERIAN_STATES;
        if (LAGOS_ABUJA.equals(option)) {
            return all.stream().filter(NyscFormDefinition::isLagosOrAbuja).toList();
        }
        if (OTHER_STATES.equals(option)) {
            return all.stream().filter(s -> !isLagosOrAbuja(s)).toList();
        }
        return all;
    }

    public static boolean isLagosOrAbuja(String state) {
        return state.equals("Lagos") || state.startsWith("FCT");
    }

    private static FieldDef text(String key, String label) {
        return new FieldDef(key, label, DETAILS, Type.TEXT, List.of());
    }
}
