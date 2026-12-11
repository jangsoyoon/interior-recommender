-- 판매가 (시연용 원화). interior-data/scripts/product_prices.py 가 products.csv 에 더한 값을 CatalogSeeder 가 적재한다.
-- 아마존 원본 가격 × 고정 환율, 원본 가격이 없으면 같은 품목 중앙값(price_estimated = true, 화면에 "예상가")
alter table product add column price_krw integer check (price_krw is null or price_krw > 0);
alter table product add column price_estimated boolean not null default false;
