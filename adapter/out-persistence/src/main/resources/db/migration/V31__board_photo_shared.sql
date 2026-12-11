-- 집 구경 공개 단위를 보드에서 사진 한 장으로 바꾼다.
-- 지금까지 공개 보드에 직접 올린 사진은 집 구경에 올린 것으로 옮기고, 보드는 모두 나만 보는 아카이브로 둔다
ALTER TABLE board_photo ADD COLUMN shared BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE board_photo ADD COLUMN shared_at TIMESTAMPTZ;

UPDATE board_photo bp
SET shared = TRUE, shared_at = bp.added_at
FROM board b
WHERE b.board_id = bp.board_id
  AND b.visibility = 'PUBLIC'
  AND bp.saved_from_board_id IS NULL;

UPDATE board SET visibility = 'PRIVATE';

CREATE INDEX idx_board_photo_shared ON board_photo (shared) WHERE shared;
