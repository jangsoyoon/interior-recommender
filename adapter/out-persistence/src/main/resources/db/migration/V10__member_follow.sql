-- 팔로우. 팔로우한 회원의 공개 보드를 "팔로우" 피드에서 모아 본다
create table member_follow
(
    follow_id   varchar(36) primary key,
    follower_id varchar(36) not null references member (member_id),
    followee_id varchar(36) not null references member (member_id),
    followed_at timestamptz not null,
    constraint uq_member_follow unique (follower_id, followee_id),
    constraint ck_member_follow_not_self check (follower_id <> followee_id)
);

-- 내가 팔로우한 회원 (최근 순)
create index idx_member_follow_follower on member_follow (follower_id, followed_at desc);
-- 나를 팔로우한 회원 수
create index idx_member_follow_followee on member_follow (followee_id);

-- 팔로우한 회원들의 공개 보드를 최근 순으로 (owner_id in (...) and visibility = 'PUBLIC')
create index idx_board_owner_public on board (owner_id, visibility, created_at desc);
