package com.swacademy.interior.recommendation.domain

/**
 * 회원 취향으로 추천 순서를 다듬는 규칙.
 *
 * 취향 점수는 학습 모델(SPiKE)의 "회원 벡터 · 상품 벡터"다. 회원 벡터는 회원이 저장한 상품 벡터의 평균이다
 * (학습 데이터의 아마존 사용자만 벡터가 있어서, 우리 회원은 저장한 상품으로 대신한다).
 *
 * 규칙
 *  1. 어울림 규칙 점수 상위 WINDOW 개 안에서만 순서를 바꾼다. 어울리지 않는 상품이 취향만으로 올라오지 않게
 *  2. 창 안에서 규칙 점수와 취향 점수를 각각 0~1로 맞춘 뒤 섞는다: (1 − WEIGHT) × 규칙 + WEIGHT × 취향
 *  3. 취향 점수가 없는 상품(학습 데이터에 없던 상품)은 중립: 창 안 취향 점수의 평균으로 본다.
 *     방 꾸미기 모델은 품목에 따라 절반 이상이 벡터가 없어서(벽 그림 33/631), 0으로 두면 그만큼 뒤로 밀린다
 *  4. 취향 점수가 하나도 없으면(모델 파일 없음, 저장한 상품 없음) 순서를 그대로 둔다
 *
 * 근거 (팀원 벡터, 아마존 사용자 5천명씩, 같은 품목 후보 30개 중 실제로 산 상품이 상위 5개에 드는 비율):
 *  - 다이닝 v3: 인기순 45.7%, 저장 1개 평균 57.6%, 3개 68.2%, 5개 71.5%
 *  - 방 꾸미기 v1: 인기순 45.3%, 저장 1개 평균 56.3%, 3개 68.9%, 5개 71.2%
 * 벡터가 같은 구매 기록으로 학습돼 실제보다 높게 나온 값이라
 * 방향성 근거다. WEIGHT 0.3 은 출발값이고, 행동 기록(버전별 저장률)으로 다시 정한다
 */
object PersonalRanking {
    const val WINDOW = 30
    const val WEIGHT = 0.3

    /** 취향 때문에 위로 올라온 상품에 붙이는 이유 (창 안 취향 점수가 이 값 이상이고, 원래 자리보다 앞으로 온 경우) */
    const val NOTE_THRESHOLD = 0.7
    const val NOTE = "저장한 상품과 취향이 비슷"

    /**
     * @param ranked 규칙 점수 순으로 정렬된 후보
     * @param taste 상품별 취향 점수 (원래 값. 크기는 상관없고 창 안에서 0~1로 맞춘다)
     */
    fun reorder(
        ranked: List<Pair<Product, ScoreBreakdown>>,
        taste: Map<ProductId, Double>,
        window: Int = WINDOW,
        weight: Double = WEIGHT,
    ): List<Pair<Product, ScoreBreakdown>> {
        if (taste.isEmpty() || ranked.size < 2) return ranked
        val head = ranked.take(window)
        val tail = ranked.drop(window)
        val tasteInHead = head.mapNotNull { (p, _) -> taste[p.id]?.let { p.id to it } }.toMap()
        if (tasteInHead.isEmpty()) return ranked

        val rule = scaled(head.associate { (p, s) -> p.id to s.total() })
        val pref = scaled(tasteInHead)
        val neutral = pref.values.average()
        val originalRank = head.withIndex().associate { (i, item) -> item.first.id to i }

        val reordered = head
            .sortedWith(
                compareByDescending<Pair<Product, ScoreBreakdown>> { (p, _) ->
                    (1 - weight) * (rule[p.id] ?: 0.0) + weight * (pref[p.id] ?: neutral)
                }.thenBy { originalRank.getValue(it.first.id) }
            )
            .mapIndexed { newRank, (p, s) ->
                val liked = (pref[p.id] ?: 0.0) >= NOTE_THRESHOLD
                if (liked && newRank < originalRank.getValue(p.id)) p to s.withNote(ScoreKind.TASTE, NOTE) else p to s
            }
        return reordered + tail
    }

    /** 0~1로 맞춘다. 모두 같으면 전부 0 (그 성분이 순서를 바꾸지 않게) */
    private fun scaled(raw: Map<ProductId, Double>): Map<ProductId, Double> {
        val lo = raw.values.min()
        val hi = raw.values.max()
        if (hi <= lo) return raw.mapValues { 0.0 }
        return raw.mapValues { (_, v) -> (v - lo) / (hi - lo) }
    }
}
