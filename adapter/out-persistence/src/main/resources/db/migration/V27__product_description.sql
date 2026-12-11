-- 상품 설명 글 (리뷰까지 정리한 프로필 또는 원문). 쇼핑 도우미의 설명 글 검색(영어 전문 검색)에 쓴다
CREATE TABLE product_description (
    item_id TEXT PRIMARY KEY,
    source  TEXT NOT NULL,
    body    TEXT NOT NULL,
    tsv     TSVECTOR GENERATED ALWAYS AS (to_tsvector('english', body)) STORED
);
CREATE INDEX idx_product_description_tsv ON product_description USING GIN (tsv);
