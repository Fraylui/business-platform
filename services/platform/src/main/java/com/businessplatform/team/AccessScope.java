package com.businessplatform.team;

/** How far a permission reaches. */
public enum AccessScope {
    /** Every branch of the business. */
    ALL,
    /** Only the branches assigned to the person. */
    BRANCH,
    /** Only the records the person created. */
    OWN
}
