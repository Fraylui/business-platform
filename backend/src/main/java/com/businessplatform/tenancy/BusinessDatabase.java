package com.businessplatform.tenancy;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** Access to exactly one business. There is no way to query another business through this handle. */
public record BusinessDatabase(UUID businessId, JdbcTemplate jdbc, TransactionTemplate transaction) {}
