-- 상품 스펙: 설명에서 뽑은 비교용 숫자 (interior-data scripts/extract_specs.py → product_specs.csv)
CREATE TABLE product_spec (
    item_id    TEXT PRIMARY KEY,
    width_cm   INTEGER,
    depth_cm   INTEGER,
    height_cm  INTEGER,
    drawers    INTEGER,
    shelves    INTEGER,
    doors      INTEGER,
    storage    SMALLINT CHECK (storage BETWEEN 0 AND 5),
    seats      INTEGER,
    assembly   TEXT,
    tone       SMALLINT CHECK (tone BETWEEN 1 AND 5),
    size       TEXT,
    highlights TEXT[] NOT NULL DEFAULT '{}'
);
