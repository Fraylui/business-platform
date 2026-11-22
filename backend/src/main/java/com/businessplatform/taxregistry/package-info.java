/**
 * SUNAT's public reduced RUC registry, loaded every week, so a RUC typed at the counter fills in the company's legal
 * name and address, and one that is no longer active is caught before an invoice is refused.
 */
@org.springframework.modulith.ApplicationModule(displayName = "RUC registry")
package com.businessplatform.taxregistry;
