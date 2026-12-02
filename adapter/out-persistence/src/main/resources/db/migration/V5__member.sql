-- 회원 (간편 로그인). 이메일·실명은 받지 않는다. 비밀번호도 없다 (카카오·구글이 인증)
create table member
(
    member_id        varchar(36)  primary key,
    provider         varchar(20)  not null,          -- KAKAO / GOOGLE
    provider_subject varchar(255) not null,          -- 제공자 쪽 회원 번호. 탈퇴하면 'withdrawn:{member_id}'로 지운다
    nickname         varchar(40)  not null,
    status           varchar(20)  not null,          -- ACTIVE / WITHDRAWN
    joined_at        timestamptz  not null,
    withdrawn_at     timestamptz,
    constraint uq_member_provider_subject unique (provider, provider_subject)
);

-- 로그인 전 가명 ID(u_xxxx) ↔ 회원. 행동 기록은 고치지 않고, 내보낼 때 이 표로 같은 사람으로 묶는다
create table anonymous_link
(
    anonymous_id varchar(64) primary key,            -- 한 가명 ID는 한 회원에게만
    member_id    varchar(36) not null references member (member_id),
    linked_at    timestamptz not null
);

create index idx_anonymous_link_member on anonymous_link (member_id);
