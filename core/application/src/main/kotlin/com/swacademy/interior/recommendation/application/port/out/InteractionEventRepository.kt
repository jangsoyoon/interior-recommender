package com.swacademy.interior.recommendation.application.port.out

import com.swacademy.interior.recommendation.domain.InteractionEvent
import org.springframework.data.repository.Repository
import java.time.Instant

/**
 * 행동 기록 저장소 (추가만 하는 로그). 재학습용 로그 내보내기의 원천이다.
 * 같은 eventId가 다시 와도 한 번만 저장한다 (화면이 재전송해도 중복되지 않게).
 */
interface InteractionEventRepository : Repository<InteractionEvent, String> {
    /** @return 실제로 새로 저장된 개수 */
    fun appendAll(events: List<InteractionEvent>): Int

    /** [from, to) 사이에 일어난 기록을 일어난 시각 순으로 (재학습용 일별 내보내기) */
    fun findOccurredBetween(from: Instant, to: Instant): List<InteractionEvent>
}
