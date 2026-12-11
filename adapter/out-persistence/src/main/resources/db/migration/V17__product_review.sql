-- 상품 상세의 리뷰 (지금은 학습 데이터인 아마존 리뷰. interior-data scripts/export_product_reviews.py)
-- 상품을 외래 키로 묶지 않는다 (카탈로그를 다시 적재해도 리뷰는 남게, 상품 테이블과 따로 적재)
create table product_review
(
    item_id     varchar(32)  not null,
    reviewer_id varchar(64)  not null,
    rating      numeric(2, 1),
    title       text         not null,
    body        text         not null,
    reviewed_at timestamptz  not null,
    primary key (item_id, reviewer_id)
);

-- 최신순 목록
create index idx_product_review_recent on product_review (item_id, reviewed_at desc);
