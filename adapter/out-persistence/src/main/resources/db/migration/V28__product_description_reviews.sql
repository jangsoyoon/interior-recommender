-- 상품마다 고른 실제 구매자 리뷰 문장 (반려동물·아이·좁은 집·청소·소음 … 상황이 드러난 것, 낮은 별점 포함).
-- 설명 글과 함께 전문 검색에 넣되, 설명 글(A)을 리뷰(B)보다 무겁게 본다
ALTER TABLE product_description ADD COLUMN reviews TEXT NOT NULL DEFAULT '';

DROP INDEX IF EXISTS idx_product_description_tsv;
ALTER TABLE product_description DROP COLUMN tsv;
ALTER TABLE product_description ADD COLUMN tsv TSVECTOR GENERATED ALWAYS AS (
    setweight(to_tsvector('english', body), 'A') || setweight(to_tsvector('english', reviews), 'B')
) STORED;
CREATE INDEX idx_product_description_tsv ON product_description USING GIN (tsv);
