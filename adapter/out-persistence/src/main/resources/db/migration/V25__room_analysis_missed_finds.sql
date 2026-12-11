-- "더 찾아 줘"를 했지만 사진에서 못 찾은 품목 (화면이 바로 알 수 있게)
ALTER TABLE room_analysis ADD COLUMN missed_finds TEXT[] NOT NULL DEFAULT '{}';
