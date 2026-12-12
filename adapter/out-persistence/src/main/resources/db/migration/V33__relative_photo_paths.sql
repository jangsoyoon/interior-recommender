-- 사진 경로를 저장소 폴더 기준 상대 경로로 바꾼다.
-- 예전에는 절대 경로(/Users/…/data/photos/{분석번호}/room.jpg)를 저장해서, 저장소 폴더 이름을 바꾸거나
-- 다른 컴퓨터에서 DB 덤프를 복원하면 경로가 모두 틀어졌다.
--   공간·분위기 사진: {분석번호}/{파일}
--   프로필 사진:      avatars/{파일}
UPDATE room_analysis
SET room_photo_path = substring(room_photo_path from '([^/\\]+[/\\][^/\\]+)$')
WHERE room_photo_path ~ '^(/|[A-Za-z]:)';

UPDATE room_analysis
SET mood_photo_path = substring(mood_photo_path from '([^/\\]+[/\\][^/\\]+)$')
WHERE mood_photo_path ~ '^(/|[A-Za-z]:)';

UPDATE member
SET avatar_path = 'avatars/' || substring(avatar_path from '([^/\\]+)$')
WHERE avatar_path ~ '^(/|[A-Za-z]:)';
