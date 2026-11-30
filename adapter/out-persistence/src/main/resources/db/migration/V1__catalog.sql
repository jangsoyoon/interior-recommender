-- 상품 카탈로그 (읽기 전용). interior-data/scripts/export_backend.py 결과를 CatalogSeeder가 적재한다.
create table product
(
    item_id        varchar(32) primary key,
    name           text        not null,
    title          text        not null,
    category       varchar(100) not null,
    scope          varchar(40) not null,
    image_url      text,
    review_count   integer     not null default 0,
    average_rating numeric(3, 2),
    rating_number  integer,
    recommendable  boolean     not null,          -- 품질 필터 통과 여부 (평점·평가 수, 시즌·업소용 제외)
    styles         text[]      not null default '{}',
    finishes       text[]      not null default '{}',
    color_names    text[]      not null default '{}', -- 세부 색상 (Walnut 등)
    color_bases    text[]      not null default '{}', -- color_names와 같은 순서의 큰 색상 (Brown 등)
    materials      text[]      not null default '{}',
    price_tier     varchar(20),
    brand          text
);

-- 추천 후보 조회: 카테고리 + 품질 필터 통과 상품만
create index idx_product_recommendable_category on product (category) where recommendable;

-- 품목 연결표: 기준 품목 → 함께 추천할 품목 (sort_order 순서로 보여 줌)
create table complement_category
(
    anchor_category varchar(100) not null,
    target_category varchar(100) not null,
    sort_order      integer      not null,
    primary key (anchor_category, target_category)
);
