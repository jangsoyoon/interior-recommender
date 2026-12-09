-- 로그인 방법을 회원에서 떼어 낸다: 한 회원에 이메일 1개 + 간편 로그인 여러 개 (계정 연결)
--  member_identity    간편 로그인 (카카오·구글·테스트)
--  member_credential  이메일·비밀번호 (해시만)
--  email_verification 이메일 인증 코드 (해시만)

create table member_identity
(
    identity_id      varchar(36)  primary key,
    member_id        varchar(36)  not null references member (member_id),
    provider         varchar(20)  not null,          -- KAKAO / GOOGLE / DEV
    provider_subject varchar(255) not null,          -- 제공자 쪽 회원 번호
    linked_at        timestamptz  not null,
    constraint uq_member_identity unique (provider, provider_subject),
    constraint uq_member_identity_provider unique (member_id, provider)  -- 한 회원에 카카오는 하나
);

create index idx_member_identity_member on member_identity (member_id);

-- 지금까지의 회원(간편 로그인)을 옮긴다. 탈퇴한 회원은 이미 번호를 지웠으므로 옮기지 않는다
insert into member_identity (identity_id, member_id, provider, provider_subject, linked_at)
select gen_random_uuid()::text, member_id, provider, provider_subject, joined_at
from member
where status = 'ACTIVE';

alter table member drop constraint uq_member_provider_subject;
alter table member drop column provider_subject;
alter table member rename column provider to joined_via;   -- 처음 가입한 방법 (KAKAO / GOOGLE / DEV / EMAIL)

create table member_credential
(
    member_id           varchar(36)  primary key references member (member_id),
    email               varchar(254) not null,           -- 소문자로 맞춰 저장 (Email.normalized)
    password_hash       varchar(100) not null,           -- BCrypt
    created_at          timestamptz  not null,
    password_changed_at timestamptz  not null,
    failed_attempts     int          not null default 0,
    locked_until        timestamptz,
    constraint uq_member_credential_email unique (email)
);

create table email_verification
(
    verification_id varchar(36)  primary key,
    email           varchar(254) not null,
    purpose         varchar(20)  not null,                -- SIGN_UP / PASSWORD_RESET
    code_hash       varchar(100) not null,
    created_at      timestamptz  not null,
    expires_at      timestamptz  not null,
    attempts        int          not null default 0,
    verified_at     timestamptz,
    consumed_at     timestamptz
);

create index idx_email_verification_email on email_verification (email, purpose, created_at desc);
