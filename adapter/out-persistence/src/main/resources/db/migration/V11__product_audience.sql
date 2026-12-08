-- 누구를 위한 상품인지 (ADULT, KIDS, BABY). interior-data 가 상품명 후보 + LLM 확인으로 붙인다.
-- 값이 없던 기존 상품은 어른용으로 본다 (거르는 규칙이 지금과 똑같이 동작).
alter table product add column audience varchar(10) not null default 'ADULT';
