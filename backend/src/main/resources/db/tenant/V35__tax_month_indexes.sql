-- Your month with SUNAT sums a whole month, and the year so far, across every branch: by day, not by branch.
CREATE INDEX sale_day_idx ON sale (sold_at);
CREATE INDEX sale_return_day_idx ON sale_return (recorded_at);
CREATE INDEX purchase_day_idx ON purchase (purchased_on);
