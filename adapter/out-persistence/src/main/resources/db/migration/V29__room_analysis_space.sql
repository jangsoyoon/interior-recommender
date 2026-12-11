-- 사진 속 공간 종류(거실·침실·다이닝 …)와 쓰는 사람(어른·아이·아기). 예전 분석은 비어 있다
ALTER TABLE room_analysis ADD COLUMN space TEXT;
ALTER TABLE room_analysis ADD COLUMN audience TEXT;
