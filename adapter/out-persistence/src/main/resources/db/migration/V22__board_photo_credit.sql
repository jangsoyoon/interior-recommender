-- 외부 사진(Unsplash 등)의 출처: 화면은 원본 주소로 보여 주고 작가·사진 페이지를 밝힌다
alter table board_photo add column source_url text;
alter table board_photo add column author_name text;
alter table board_photo add column author_url text;
alter table board_photo add column page_url text;
