-- 시연 회원이 지운 학습 데이터 리뷰 (원본 product_review·리뷰어 CSV 는 그대로 두고, 이 회원에게만 숨긴다)
-- 내 리뷰·상품 리뷰 목록·별점 요약에서 빠지고, 구매 기록에는 산 상품으로 남는다
create table hidden_reviewer_review
(
    member_id varchar(36) not null references member (member_id) on delete cascade,
    item_id   varchar(32) not null,
    hidden_at timestamptz not null,
    primary key (member_id, item_id)
);
