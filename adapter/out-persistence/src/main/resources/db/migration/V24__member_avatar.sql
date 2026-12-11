-- 회원 프로필 사진 (없으면 화면이 기본 버섯집 아이콘을 그린다)
ALTER TABLE member ADD COLUMN avatar_path VARCHAR(500) NULL;
