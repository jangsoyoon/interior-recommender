package com.swacademy.interior.analysis.application.port.out

/** 분석 작업 큐. 지금은 Redis Streams, 작업 종류가 늘면 Kafka로 교체할 수 있다. */
interface AnalysisJobQueuePort {
    fun enqueue(analysisId: String)
}
