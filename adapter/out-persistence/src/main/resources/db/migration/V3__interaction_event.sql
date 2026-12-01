-- 추천에 대한 사용자 행동 기록 (팀 공통 약속 ③ 행동 로그 형식). 추가만 하고 수정하지 않는다.
create table interaction_event
(
    event_id          varchar(64) primary key,
    event_type        varchar(20)  not null,   -- impression, click, save
    occurred_at       timestamptz  not null,
    domain            varchar(40)  not null,
    user_id           varchar(64)  not null,   -- 가명 ID (개인정보 없음)
    session_id        varchar(64)  not null,
    recommendation_id varchar(64)  not null,
    item_id           varchar(32)  not null,
    anchor_item_id    varchar(32),
    position          integer      not null,
    surface           varchar(100) not null,
    model_version     varchar(64)  not null,
    context           jsonb        not null default '{}',
    received_at       timestamptz  not null default now()
);

-- 재학습용 일별 내보내기, 버전별 성과 비교
create index idx_interaction_event_occurred_at on interaction_event (occurred_at);
create index idx_interaction_event_model_version on interaction_event (model_version, event_type);
