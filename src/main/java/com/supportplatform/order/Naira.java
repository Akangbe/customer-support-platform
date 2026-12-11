package com.supportplatform.order;

import java.text.NumberFormat;
import java.util.Locale;

/** "₦150,000" from 15000000 kobo. Kobo are shown only when there are some. */
public final class Naira {

    private Naira() {
    }

    public static String format(long kobo) {
        NumberFormat format = NumberFormat.getNumberInstance(Locale.US);
        format.setMinimumFractionDigits(kobo % 100 == 0 ? 0 : 2);
        format.setMaximumFractionDigits(2);
        return "₦" + format.format(kobo / 100.0);
    }
}
