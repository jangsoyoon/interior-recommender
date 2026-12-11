package com.swacademy.interior.analysis.application.port.out

/** 분석 작업 큐. 지금은 Redis Streams, 작업 종류가 늘면 Kafka로 교체할 수 있다. */
interface AnalysisJobQueuePort {
    fun enqueue(analysisId: String)

    /** 분석이 끝난 사진에서 한 품목(category)을 더 찾아 달라는 작업 (워커가 위치를 찾아 /found 로 알린다) */
    fun enqueueFind(analysisId: String, category: String)
}
