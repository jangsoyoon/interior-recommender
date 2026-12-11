-- 주문 진행 단계: PLACED(주문 완료) → PREPARING(상품 준비중) → SHIPPING(배송중) → DELIVERED(배송 완료), CANCELLED(취소)
alter table shop_order add column shipped_at timestamptz;
alter table shop_order add column delivered_at timestamptz;
alter table shop_order add column cancelled_at timestamptz;
alter table shop_order add constraint chk_shop_order_status
    check (status in ('PLACED', 'PREPARING', 'SHIPPING', 'DELIVERED', 'CANCELLED'));
-- 배송을 따라갈 주문만 빨리 찾는다 (시연용 배송 진행 스케줄러)
create index idx_shop_order_in_progress on shop_order (placed_at) where status in ('PLACED', 'PREPARING', 'SHIPPING');
