# out-embedding (2단계)

`ImageSimilarityPort` 구현.

- 파이썬에서 만든 `image_emb.npy`(24,278 × 512, 정규화됨)를 JVM이 읽기 쉬운 형식(float32 바이너리 + ID 목록)으로 내보낸다.
- 시작할 때 메모리에 올리고, 기준 상품 벡터와 후보 벡터의 내적으로 코사인 유사도를 계산한다.
- 상품이 크게 늘어나면 PostgreSQL pgvector로 옮긴다 (포트 뒤라 어댑터만 교체).
