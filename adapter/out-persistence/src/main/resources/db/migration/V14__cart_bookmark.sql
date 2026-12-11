-- 장바구니: 회원마다 하나 (회원 번호가 곧 장바구니 번호)
create table cart
(
    member_id varchar(36) primary key references member (member_id)
);

-- 장바구니의 상품 한 줄. 상품은 외래 키로 묶지 않는다 (카탈로그를 다시 적재해 상품이 빠져도 장바구니는 남게)
-- 같은 상품을 두 줄로 두지 않는 규칙은 도메인(Cart.add)이 지킨다 (board_pin 과 같은 이유로 유일 제약을 두지 않는다)
create table cart_line
(
    member_id  varchar(36) not null references cart (member_id) on delete cascade,
    line_order integer     not null,
    item_id    varchar(32) not null,
    quantity   integer     not null check (quantity between 1 and 99),
    added_at   timestamptz not null,
    primary key (member_id, line_order)
);

-- 북마크 (마음에 든 상품)
create table bookmark
(
    bookmark_id varchar(36) primary key,
    member_id   varchar(36) not null references member (member_id),
    item_id     varchar(32) not null,
    saved_at    timestamptz not null,
    constraint uq_bookmark unique (member_id, item_id)
);

-- 내 북마크 (최근 순)
create index idx_bookmark_member on bookmark (member_id, saved_at desc);
