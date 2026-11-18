-- Businesses now choose from a published list and can still describe anything that is not on it.
ALTER TABLE tenant
    ADD COLUMN other_activity text CHECK (other_activity IS NULL OR btrim(other_activity) <> '');

CREATE TABLE tenant_category (
    tenant_id     uuid NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    category_code text NOT NULL CHECK (category_code ~ '^[a-z]+(-[a-z]+)*$'),
    PRIMARY KEY (tenant_id, category_code)
);

CREATE INDEX tenant_category_code_idx ON tenant_category (category_code);

-- Earlier free-text answers are kept as the business wrote them.
UPDATE tenant t
SET other_activity = previous.activities
FROM (
    SELECT tenant_id, string_agg(activity, ', ' ORDER BY activity) AS activities
    FROM tenant_activity
    GROUP BY tenant_id
) previous
WHERE previous.tenant_id = t.id;

DROP TABLE tenant_activity;
