-- A sale made without internet keeps the reference printed on its ticket and is marked when its price had changed meanwhile.
ALTER TABLE sale
    ADD COLUMN offline_ref   text    UNIQUE CHECK (offline_ref ~ '^[A-Z0-9-]{4,40}$'),
    ADD COLUMN price_changed boolean NOT NULL DEFAULT false;

-- Each business decides whether its counter keeps selling when the connection drops.
ALTER TABLE sale_setting
    ADD COLUMN allow_offline_sale boolean NOT NULL DEFAULT true;
