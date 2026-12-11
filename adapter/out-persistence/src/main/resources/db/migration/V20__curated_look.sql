-- 집구경 큐레이터가 꾸민 방 (카탈로그 상품으로 꾸민 방. 실제 사람의 집이 아님)
create table curated_look
(
    look_id    varchar(36) primary key,
    theme      text        not null,
    title      text        not null,
    story      text        not null,
    created_at timestamptz not null
);
create index idx_curated_look_created on curated_look (created_at desc);

create table curated_look_item
(
    look_id    varchar(36) not null references curated_look (look_id) on delete cascade,
    line_order integer     not null,
    item_id    varchar(32) not null,
    note       text        not null,
    primary key (look_id, line_order)
);
