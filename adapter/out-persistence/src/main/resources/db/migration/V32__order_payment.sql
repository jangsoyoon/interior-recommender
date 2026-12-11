-- 토스페이먼츠 결제: 결제하기 → PENDING_PAYMENT(결제 대기) → 서버 승인 → PLACED(주문 완료)
alter table shop_order add column payment_key varchar(200);
alter table shop_order add column paid_at timestamptz;
alter table shop_order drop constraint chk_shop_order_status;
alter table shop_order add constraint chk_shop_order_status
    check (status in ('PENDING_PAYMENT', 'PLACED', 'PREPARING', 'SHIPPING', 'DELIVERED', 'CANCELLED'));
create unique index uq_shop_order_payment_key on shop_order (payment_key) where payment_key is not null;
