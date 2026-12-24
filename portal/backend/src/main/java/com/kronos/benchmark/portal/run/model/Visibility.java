package com.kronos.benchmark.portal.run.model;

/** Who may read the report of a finished run. */
public enum Visibility {
    /** The owner and the administrators. The default, also for runs without an ownership file. */
    PRIVATE,
    /** Everybody who may use this Kronos, in a reduced form. It gives no other right. */
    SHARED
}
