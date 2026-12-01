-- 공간 사진의 CLIP 이미지 벡터 (float32 리틀엔디안 바이트). 공간에 어울리는 첫 가구를 고를 때 상품 사진과 비교한다.
alter table room_analysis add column image_embedding bytea;
