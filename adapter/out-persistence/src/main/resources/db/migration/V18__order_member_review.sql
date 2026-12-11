-- 주문 (결제는 아직 없어서 주문하면 바로 PLACED. 토스 결제를 붙이면 PAID 단계가 생긴다)
create table shop_order
(
    order_id  varchar(36) primary key,
    member_id varchar(36) not null references member (member_id),
    status    varchar(20) not null,
    placed_at timestamptz not null
);
create index idx_shop_order_member on shop_order (member_id, placed_at desc);

-- 주문의 상품 한 줄: 주문 시점 이름·가격 (상품은 외래 키로 묶지 않는다: 카탈로그가 바뀌어도 주문은 그대로)
create table shop_order_line
(
    order_id       varchar(36) not null references shop_order (order_id) on delete cascade,
    line_order     integer     not null,
    item_id        varchar(32) not null,
    name           text        not null,
    unit_price_krw integer     not null check (unit_price_krw >= 0),
    quantity       integer     not null check (quantity between 1 and 99),
    primary key (order_id, line_order)
);
create index idx_shop_order_line_item on shop_order_line (item_id);

-- 회원이 쓴 상품 리뷰 (산 상품에만). 회원·상품 한 쌍에 하나
create table member_review
(
    review_id  varchar(36) primary key,
    member_id  varchar(36) not null references member (member_id),
    item_id    varchar(32) not null,
    rating     integer     not null check (rating between 1 and 5),
    title      text        not null,
    body       text        not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    constraint uq_member_review unique (member_id, item_id)
);
create index idx_member_review_item on member_review (item_id, created_at desc);
