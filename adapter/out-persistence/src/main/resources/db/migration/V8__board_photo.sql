-- 추구미 보드에 올린 사진. 사진 파일과 분석 결과는 공간 분석(room_analysis)이 가지고, 여기는 어떤 사진을 모았는지만 둔다.
-- 사진은 저장할 때 위치(GPS)·촬영 기기 같은 메타데이터를 모두 지운 JPEG로 다시 만든다 (PhotoSanitizer)
-- 같은 사진을 두 번 붙이지 않는 규칙은 도메인(Board.addPhoto)이 지킨다 (board_pin과 같은 이유로 유일 제약 없음)
create table board_photo
(
    board_id    varchar(36) not null references board (board_id) on delete cascade,
    photo_order integer     not null,
    analysis_id varchar(36) not null references room_analysis (analysis_id),
    added_at    timestamptz not null,
    primary key (board_id, photo_order)
);

-- 사진 하나가 어느 보드에 붙어 있는지 찾을 때 (사진 지우기·공개 여부 확인)
create index idx_board_photo_analysis on board_photo (analysis_id);
