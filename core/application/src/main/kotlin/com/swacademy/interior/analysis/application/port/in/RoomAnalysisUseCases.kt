package com.swacademy.interior.analysis.application.port.`in`

import com.swacademy.interior.analysis.application.port.out.PhotoKind
import com.swacademy.interior.analysis.application.port.out.StoredPhoto
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomFurniture
import com.swacademy.interior.analysis.domain.RoomProfile
import com.swacademy.interior.analysis.domain.SpaceType
import com.swacademy.interior.recommendation.domain.Audience

/** 공간 사진(필수)과 분위기 사진(선택)을 받아 분석 작업을 등록한다. 분석은 워커가 비동기로 처리한다. */
interface RequestRoomAnalysisUseCase {
    fun request(command: RequestRoomAnalysisCommand): RoomAnalysis
}

data class RequestRoomAnalysisCommand(
    val roomPhoto: PhotoUpload,
    val moodPhoto: PhotoUpload? = null,
    /** 무슨 공간인지 (고르지 않았으면 null) */
    val space: SpaceType? = null,
    /** 누가 쓰는 공간인지 (고르지 않았으면 null) */
    val audience: Audience? = null,
)

/** 업로드된 사진. 웹 계층의 MultipartFile에 의존하지 않도록 바이트와 메타데이터만 담는다. */
class PhotoUpload(
    val originalFilename: String?,
    val contentType: String?,
    val bytes: ByteArray,
)

/**
 * 분석에 올린 사진(공간·분위기)을 다시 내준다 (결과 화면을 새로고침해도 사진이 보이게).
 * 보드에 붙은 추구미 사진은 보드의 공개 규칙을 따라야 해서 여기서는 내주지 않는다 (보드 사진 API로만).
 */
fun interface GetRoomPhotoUseCase {
    /** 없는 분석·사진이거나 보드 사진이면 RoomAnalysisException.PhotoNotFound / NotFound */
    fun photo(analysisId: String, kind: PhotoKind): StoredPhoto
}

interface GetRoomAnalysisUseCase {
    fun get(analysisId: String): RoomAnalysis
}

/**
 * 분석과 그 사진 파일을 완전히 지운다 (사용자가 사진을 빼거나 보드를 지웠을 때).
 * 기록은 트랜잭션 안에서, 파일은 커밋이 끝난 뒤에 지운다 (롤백되면 파일도 남아 있게).
 * 누군가 "내 공간"에 저장해 둔 분석은 지우지 않는다 (보드에서 실제 집 사진을 빼도 내 공간에는 남게)
 */
fun interface DiscardRoomAnalysisUseCase {
    /** 없는 분석이면 아무것도 하지 않는다 (여러 번 불러도 같은 결과) */
    fun discard(analysisId: String)
}

/** 워커가 분석 시작·완료·실패를 알린다 (내부 API로 호출). 상태 변경은 도메인 메서드로만 한다. */
interface RecordRoomAnalysisResultUseCase {
    fun markProcessing(analysisId: String)

    /**
     * @param embedding 공간 사진의 CLIP 벡터 (상품 이미지 임베딩과 같은 모델). 없으면 속성만 저장
     * @param furnitureEmbeddings 가구(profile.furniture)마다 그 위치를 잘라 만든 벡터. 비우거나 같은 개수
     */
    fun complete(
        analysisId: String,
        profile: RoomProfile,
        embedding: FloatArray? = null,
        furnitureEmbeddings: List<FloatArray?> = emptyList(),
    )
    fun fail(analysisId: String, reason: String)

    /** 워커가 "더 찾아 줘" 작업에서 찾은 가구. @return 가구 순서(index) */
    fun addFound(analysisId: String, piece: RoomFurniture, embedding: FloatArray?): Int

    /** 워커가 "더 찾아 줘" 품목을 사진에서 못 찾았다 */
    fun findMissed(analysisId: String, category: String)
}

/**
 * 사진에서 품목 하나를 더 찾아 달라고 한다 (+ 로 찍히지 않은 이불·조명 등). 찾는 일은 워커가 하고,
 * 찾으면 분석에 가구가 하나 늘어난다 (화면은 분석을 다시 읽어 확인한다). 이미 있는 품목이면 작업을 넣지 않는다
 */
fun interface FindInPhotoUseCase {
    /** @return 이미 사진에 있어서 바로 쓸 수 있으면 그 가구 순서, 찾기 시작했으면 null */
    fun find(analysisId: String, category: String): Int?
}
