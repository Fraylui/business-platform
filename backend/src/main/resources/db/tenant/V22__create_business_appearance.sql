-- The color each business shows its people. Only the offered accents are allowed, so text always stays readable.
CREATE TABLE business_appearance (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    accent    text    NOT NULL DEFAULT 'PLATFORM'
              CHECK (accent IN ('PLATFORM', 'ORANGE', 'RED', 'ROSE', 'VIOLET', 'BLUE', 'TEAL', 'GREEN', 'AMBER', 'GRAPHITE'))
);

INSERT INTO business_appearance DEFAULT VALUES;
