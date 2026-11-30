-- 공간 사진 분석 작업. 상태는 도메인 메서드(RoomAnalysis)로만 바뀐다.
create table room_analysis
(
    analysis_id     varchar(36) primary key,
    room_photo_path text        not null,
    mood_photo_path text,
    status          varchar(20) not null,     -- PENDING, PROCESSING, DONE, FAILED
    failure_reason  varchar(500),
    requested_at    timestamptz not null,
    completed_at    timestamptz,
    styles          text[]      not null default '{}',
    colors          text[]      not null default '{}',
    finishes        text[]      not null default '{}',
    materials       text[]      not null default '{}'
);

create index idx_room_analysis_status on room_analysis (status);
