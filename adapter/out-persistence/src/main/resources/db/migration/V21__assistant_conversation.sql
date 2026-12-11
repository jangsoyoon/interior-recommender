-- 쇼핑 도우미 대화 (로그인 회원만, 도우미 창의 "이전 대화")
create table assistant_conversation
(
    conversation_id varchar(36) primary key,
    member_id       varchar(36) not null references member (member_id),
    title           text        not null,
    created_at      timestamptz not null,
    updated_at      timestamptz not null
);
create index idx_assistant_conversation_member on assistant_conversation (member_id, updated_at desc);

create table assistant_turn
(
    conversation_id varchar(36) not null references assistant_conversation (conversation_id) on delete cascade,
    turn_order      integer     not null,
    role            varchar(10) not null,
    text            text        not null,
    product_ids     text        not null default '',
    choices         text        not null default '',
    notes           text        not null default '',
    primary key (conversation_id, turn_order)
);
