-- Numbers for the barcodes the system prints on labels. Each business counts on its own; the code carries GS1's
-- in-store prefix 20, which no factory barcode uses.
CREATE SEQUENCE internal_barcode_seq START 1 MAXVALUE 9999999999;
