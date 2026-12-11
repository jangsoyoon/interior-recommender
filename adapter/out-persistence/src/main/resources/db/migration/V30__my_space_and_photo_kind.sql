-- 보드 사진이 실제 집 사진인지 스타일 사진인지. 예전 사진은 스타일로 둔다
ALTER TABLE board_photo ADD COLUMN photo_kind TEXT NOT NULL DEFAULT 'STYLE';

-- 내 공간: 회원이 저장한 분석. 분석이 지워지면 같이 지운다
CREATE TABLE my_space
(
    space_id    VARCHAR(36) PRIMARY KEY,
    member_id   VARCHAR(36) NOT NULL REFERENCES member (member_id),
    analysis_id VARCHAR(36) NOT NULL REFERENCES room_analysis (analysis_id) ON DELETE CASCADE,
    name        TEXT        NOT NULL,
    space       TEXT,
    audience    TEXT,
    saved_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_my_space UNIQUE (member_id, analysis_id)
);
CREATE INDEX idx_my_space_member ON my_space (member_id, saved_at DESC);
CREATE INDEX idx_my_space_analysis ON my_space (analysis_id);
