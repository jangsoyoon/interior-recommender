-- 공간 분석에 포인트 색과 가구별 속성 추가
--  accent_colors: 작은 소품(침구·쿠션·커튼)의 포인트 색. 주된 색만 물으면 빠지던 테라코타·세이지 같은 색
--  furniture: 사진 속 가구마다 한 줄 "품목|색;색|마감|소재;소재|x0;y0;x1;y1" (RoomFurniture.encode)
alter table room_analysis
    add column accent_colors text[] not null default '{}',
    add column furniture     text[] not null default '{}';
