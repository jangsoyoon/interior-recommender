-- 사진 속 가구마다 그 위치(box)를 잘라 만든 CLIP 이미지 벡터 (추구미 사진의 "+ 비슷한 상품" 용)
-- furniture 칼럼과 같은 순서로 한 칸에 하나: float32 리틀엔디안 바이트의 Base64, 없으면 빈 문자열
-- 이 변경 전에 끝난 분석은 빈 배열이라, 그 사진의 가구는 속성(마감·소재·색)만으로 찾는다
alter table room_analysis
    add column furniture_embeddings text[] not null default '{}';
