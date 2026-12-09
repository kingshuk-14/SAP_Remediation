package com.s4cc.abap;

/** Safety class of a rewrite. AUTO is the only class applied without a human reading the diff. */
public enum Safety {
    /** Semantics-preserving, statement-local, mechanically justifiable. Written automatically. */
    AUTO,
    /** A concrete code change will compile, but the semantics or the surrounding flow need a human. */
    REVIEW,
    /** No code is changed. A structured TODO block with the SAP reference is emitted instead. */
    GUIDANCE
}
