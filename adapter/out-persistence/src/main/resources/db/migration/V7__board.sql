-- 보드 (우리 집 / 추구미). 기본은 비공개, 주인이 직접 공개로 바꾼다
create table board
(
    board_id   varchar(36) primary key,
    owner_id   varchar(36) not null references member (member_id),
    kind       varchar(20) not null,             -- HOME / INSPIRATION
    title      varchar(40) not null,
    visibility varchar(20) not null,             -- PRIVATE / PUBLIC
    created_at timestamptz not null
);

create index idx_board_owner on board (owner_id, created_at desc);
create index idx_board_public on board (visibility, created_at desc);

-- 보드에 담은 상품. 상품은 외래 키로 묶지 않는다 (카탈로그를 다시 적재해 상품이 빠져도 보드는 남게)
-- 같은 상품을 두 번 담지 않는 규칙은 도메인(Board.pin)이 지킨다. (board_id, item_id) 유일 제약을 두지 않는 이유:
-- 중간 상품을 빼면 Hibernate가 뒤 상품들을 한 칸씩 앞으로 고쳐 쓰는데, 그 사이에 같은 상품이 잠깐 두 줄이 된다
create table board_pin
(
    board_id    varchar(36) not null references board (board_id) on delete cascade,
    pin_order   integer     not null,
    item_id     varchar(32) not null,
    analysis_id varchar(36),
    pinned_at   timestamptz not null,
    primary key (board_id, pin_order)
);
