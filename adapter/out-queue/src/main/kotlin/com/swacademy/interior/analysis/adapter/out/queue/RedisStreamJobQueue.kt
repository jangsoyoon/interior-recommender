package com.swacademy.interior.analysis.adapter.out.queue

import com.swacademy.interior.analysis.application.port.out.AnalysisJobQueuePort
import org.slf4j.LoggerFactory
import org.springframework.data.redis.connection.stream.StreamRecords
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component

/**
 * 분석 작업을 Redis Stream(room-analysis)에 넣는다.
 * 워커는 XREADGROUP으로 읽고, 처리 후 XACK 한다 (처리 도중 죽으면 다른 워커가 다시 가져갈 수 있음).
 */
@Component
class RedisStreamJobQueue(
    private val redis: StringRedisTemplate,
) : AnalysisJobQueuePort {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun enqueue(analysisId: String) {
        val record = StreamRecords.string(mapOf("analysisId" to analysisId)).withStreamKey(STREAM_KEY)
        val recordId = redis.opsForStream<String, String>().add(record)
        log.info("분석 작업 등록: {} (stream {} / {})", analysisId, STREAM_KEY, recordId)
    }

    /** 같은 스트림에 find 필드를 붙여 넣는다 (워커가 find 가 있으면 "그 품목 위치 찾기"로 처리) */
    override fun enqueueFind(analysisId: String, category: String) {
        val record = StreamRecords.string(mapOf("analysisId" to analysisId, "find" to category)).withStreamKey(STREAM_KEY)
        val recordId = redis.opsForStream<String, String>().add(record)
        log.info("사진 속 품목 찾기 등록: {} {} (stream {} / {})", analysisId, category, STREAM_KEY, recordId)
    }

    companion object {
        const val STREAM_KEY = "room-analysis"
    }
}
