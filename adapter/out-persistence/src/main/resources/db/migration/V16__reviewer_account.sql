-- 회원 ↔ 학습 모델의 사용자 (시연 회원: 학습 데이터 리뷰어 한 명 = 회원 한 명)
-- 이 연결이 있는 회원은 첫 화면에서 그 사용자 벡터(user_emb.f32)로 추천받는다
create table reviewer_account
(
    member_id   varchar(36) primary key references member (member_id),
    model       varchar(16) not null,          -- DINING / ROOM
    reviewer_id varchar(64) not null,          -- 모델의 user_ids.txt 에 있는 ID
    linked_at   timestamptz not null,
    constraint uq_reviewer_account unique (model, reviewer_id)
);
