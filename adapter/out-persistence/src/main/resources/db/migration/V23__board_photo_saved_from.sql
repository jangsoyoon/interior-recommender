-- 핀터레스트처럼 남의 공개 보드 사진을 내 보드에 "저장": 원래 사진·분석을 함께 쓰고, 처음 올린 보드를 남긴다
alter table board_photo add column saved_from_board_id varchar(36);
create index idx_board_photo_saved_from on board_photo (saved_from_board_id);
