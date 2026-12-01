-- How each food business works. One row; the defaults serve a business that never opens the settings.
CREATE TABLE food_setting (
    singleton            boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    stock_moment         text    NOT NULL DEFAULT 'ON_CHARGE' CHECK (stock_moment IN ('ON_CHARGE', 'ON_KITCHEN')),
    split_bill           boolean NOT NULL DEFAULT true,
    open_orders_at_close text    NOT NULL DEFAULT 'WARN' CHECK (open_orders_at_close IN ('WARN', 'BLOCK')),
    takeaway_name        text    NOT NULL DEFAULT 'OPTIONAL' CHECK (takeaway_name IN ('NEVER', 'OPTIONAL', 'ALWAYS'))
);

INSERT INTO food_setting DEFAULT VALUES;

-- Businesses created before this version get the new permissions in their starting roles.
INSERT INTO role_permission (role_id, permission, scope)
SELECT r.id, p.permission, p.scope
FROM role r
JOIN (VALUES ('OWNER', 'TABLES_SERVE', 'ALL'), ('OWNER', 'KITCHEN_VIEW', 'ALL'),
             ('ADMINISTRATOR', 'TABLES_SERVE', 'ALL'), ('ADMINISTRATOR', 'KITCHEN_VIEW', 'ALL'),
             ('MANAGER', 'TABLES_SERVE', 'BRANCH'), ('MANAGER', 'KITCHEN_VIEW', 'BRANCH'),
             ('CASHIER', 'TABLES_SERVE', 'BRANCH')) AS p (template, permission, scope)
  ON r.template_code = p.template
ON CONFLICT DO NOTHING;

-- And the two suggested roles, unless the business already named one of its own that way. A new business has no
-- roles yet when this runs: it gets them, with the rest, from the role templates.
INSERT INTO role (template_code, name)
SELECT t.code, t.name FROM (VALUES ('WAITER', 'Mozo'), ('KITCHEN', 'Cocina')) AS t (code, name)
WHERE EXISTS (SELECT 1 FROM role)
ON CONFLICT DO NOTHING;

INSERT INTO role_permission (role_id, permission, scope)
SELECT r.id, p.permission, p.scope
FROM role r
JOIN (VALUES ('WAITER', 'TABLES_SERVE', 'BRANCH'), ('WAITER', 'REPORT_VIEW', 'OWN'), ('KITCHEN', 'KITCHEN_VIEW', 'BRANCH')) AS p (template, permission, scope)
  ON r.template_code = p.template
ON CONFLICT DO NOTHING;
